package br.com.kira.kirabackend.integracao;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.util.KiraTimeZone;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Indicadores do admin pela API, com o Postgres de verdade: o que cada número conta, a borda do período
 * e quais contas entram. Os dados são criados uma vez, pelas rotas reais, e nenhum teste os altera.
 *
 * <pre>
 * Clientes:  ana, bia, duda (bloqueada), eva (bloqueada, com e-mail parecido com o de conta excluída)
 *            e carol (excluída pela rota de exclusão)
 * Estúdios:  salao, iris (bloqueada) e espaco (excluído)
 * Agendamentos no salao: PENDENTE e CONFIRMADO (ana), CANCELADO e REAGENDADO (bia),
 *            CONCLUIDO de ana, de bia e de carol
 * Avaliações: 3 (as duas do atendimento de ana e a de bia)
 * Verificações em análise: 2 (ana e salao); bia está verificada e iris, reprovada
 * No último instante de 10/03/2020: ana, salao, o PENDENTE, a avaliação da ana e a verificação dela
 * No primeiro de 11/03/2020: bia, iris, o CONFIRMADO, a avaliação do salao e a verificação dele
 * </pre>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class AdminIndicadoresComBancoRealTest {

    private static final String INDICADORES = "/api/admin/indicadores";
    private static final String SENHA = "Senha1234";
    private static final String DIA = "2020-03-10";
    private static final String DIA_SEGUINTE = "2020-03-11";
    private static final String ULTIMO_INSTANTE_DO_DIA = DIA + " 23:59:59.999999";
    private static final String PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE = DIA_SEGUINTE + " 00:00:00";

    @Container
    private static final PostgreSQLContainer<?> BANCO = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configurar(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", BANCO::getJdbcUrl);
        registro.add("spring.datasource.username", BANCO::getUsername);
        registro.add("spring.datasource.password", BANCO::getPassword);
        registro.add("jwt.secret", () -> "segredo-usado-so-neste-teste-".repeat(4));
        registro.add("jwt.refresh-expiration", () -> "604800000");
    }

    @LocalServerPort
    private int porta;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private JavaMailSender email;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();
    private final LocalDate hoje = LocalDate.now(KiraTimeZone.DEFAULT);

    private record Conta(String id, String token) {}

    private static Conta admin;
    // Usados só na montagem dos dados: todos os agendamentos são neste estúdio
    private static Conta salao;
    private static String servico;

    @BeforeEach
    void preparar() throws Exception {
        if (admin != null) {
            return;
        }
        Conta ana = novaCliente("ana", "52998224725");
        Conta bia = novaCliente("bia", "11144477735");
        Conta carol = novaCliente("carol", "39053344705");
        Conta duda = novaCliente("duda", "12345678909");
        Conta eva = novaCliente("eva", "86288366757");
        salao = novoEstudio("salao", "cnpj", "11444777000161", "ESTABELECIMENTO");
        Conta espaco = novoEstudio("espaco", "cnpj", "12345678000195", "ESTABELECIMENTO");
        Conta iris = novoEstudio("iris", "cpf", "71428793860", "AUTONOMA");
        servico = esperar(200, "GET", "/api/empresas/" + salao.id() + "/servicos", null, salao.token())
                .get(0).get("id").asText();

        String pendente = agendar(ana, 8);
        String confirmado = agendar(ana, 9);
        esperar(200, "PATCH", "/api/agendamentos/" + confirmado + "/confirmar", null, salao.token());
        esperar(200, "PATCH", "/api/agendamentos/" + agendar(bia, 10) + "/cancelar", null, bia.token());
        esperar(200, "PATCH", "/api/agendamentos/" + agendar(bia, 11) + "/reagendar/cliente",
                Map.of("novaDataHoraInicio", hoje.plusDays(5) + "T11:00:00"), bia.token());
        String atendimentoDaAna = concluido(ana, 12);
        avaliar("cliente", atendimentoDaAna, ana);
        avaliar("empresa", atendimentoDaAna, salao);
        avaliar("cliente", concluido(bia, 13), bia);
        concluido(carol, 14);

        verificacao(ana, "CLIENTE", "IN_REVIEW");
        verificacao(bia, "CLIENTE", "VERIFIED");
        verificacao(salao, "EMPRESA", "IN_REVIEW");
        verificacao(iris, "EMPRESA", "REJECTED");

        esperar(204, "DELETE", "/api/perfil", Map.of("senha", SENHA), carol.token());
        esperar(204, "DELETE", "/api/perfil", Map.of("senha", SENHA), espaco.token());
        jdbc.update("update usuario set ativo = false where id in (?::uuid, ?::uuid, ?::uuid)",
                duda.id(), iris.id(), eva.id());
        // Começa como o e-mail da conta excluída, mas tem "@": é uma conta bloqueada comum
        jdbc.update("update usuario set email = ? where id = ?::uuid",
                Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + "eva@example.com", eva.id());

        criadaEm("usuario", "id", ana.id(), ULTIMO_INSTANTE_DO_DIA);
        criadaEm("usuario", "id", salao.id(), ULTIMO_INSTANTE_DO_DIA);
        criadaEm("agendamento", "id", pendente, ULTIMO_INSTANTE_DO_DIA);
        criadaEm("verificacao_identidade", "usuario_id", ana.id(), ULTIMO_INSTANTE_DO_DIA);
        criadaEm("usuario", "id", bia.id(), PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE);
        criadaEm("usuario", "id", iris.id(), PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE);
        criadaEm("agendamento", "id", confirmado, PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE);
        criadaEm("verificacao_identidade", "usuario_id", salao.id(), PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE);
        jdbc.update("update avaliacao set data_criacao = ?::timestamp where agendamento_id = ?::uuid"
                + " and tipo_avaliador = 'CLIENTE'", ULTIMO_INSTANTE_DO_DIA, atendimentoDaAna);
        jdbc.update("update avaliacao set data_criacao = ?::timestamp where agendamento_id = ?::uuid"
                + " and tipo_avaliador = 'EMPRESA'", PRIMEIRO_INSTANTE_DO_DIA_SEGUINTE, atendimentoDaAna);

        admin = novoAdmin();
    }

    // ---------- contagens ----------

    @Test
    @DisplayName("Sem período: conta tudo, com todos os status de agendamento e as duas datas nulas")
    void semPeriodo() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES, null, admin.token());

        assertEquals(indicadores(null, null, 4, 2,
                Map.of("PENDENTE", 1, "CONFIRMADO", 1, "CANCELADO", 1, "CONCLUIDO", 3, "REAGENDADO", 1), 3, 2),
                resposta);
        assertEquals(7, resposta.get("totalAgendamentos").asInt());
    }

    @Test
    @DisplayName("Conta excluída fica fora dos usuários; a bloqueada e a de e-mail parecido continuam contando")
    void excluidaForaBloqueadaDentro() throws Exception {
        JsonNode usuarios = esperar(200, "GET", INDICADORES, null, admin.token()).get("usuarios");

        // O banco tem 5 clientes, 3 estúdios e 1 admin: saíram da conta só a carol e o espaco, excluídos, e o admin
        assertEquals(5, jdbc.queryForObject("select count(*) from cliente", Integer.class));
        assertEquals(3, jdbc.queryForObject("select count(*) from empresa", Integer.class));
        assertEquals(1, jdbc.queryForObject("select count(*) from admin", Integer.class));
        assertEquals(4, usuarios.get("clientes").asInt());
        assertEquals(2, usuarios.get("estudios").asInt());
    }

    @Test
    @DisplayName("A regra de conta excluída do SQL dá o mesmo total que Usuario.foiExcluida() conta por conta")
    void mesmaRegraDoMetodo() throws Exception {
        List<Usuario> contas = usuarioRepository.findAll();
        long clientes = contas.stream().filter(c -> c instanceof Cliente && !c.foiExcluida()).count();
        long estudios = contas.stream().filter(c -> c instanceof Empresa && !c.foiExcluida()).count();

        JsonNode usuarios = esperar(200, "GET", INDICADORES, null, admin.token()).get("usuarios");

        assertEquals(clientes, usuarios.get("clientes").asLong());
        assertEquals(estudios, usuarios.get("estudios").asLong());
    }

    // ---------- período ----------

    @Test
    @DisplayName("O que foi criado no último instante do dia de dataFim entra; no primeiro do dia seguinte, não")
    void bordaDoFim() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES + "?dataInicio=" + DIA + "&dataFim=" + DIA, null,
                admin.token());

        assertEquals(indicadores(DIA, DIA, 1, 1, Map.of("PENDENTE", 1), 1, 1), resposta);
    }

    @Test
    @DisplayName("O que foi criado no primeiro instante do dia de dataInicio entra; no último da véspera, não")
    void bordaDoInicio() throws Exception {
        JsonNode resposta = esperar(200, "GET",
                INDICADORES + "?dataInicio=" + DIA_SEGUINTE + "&dataFim=" + DIA_SEGUINTE, null, admin.token());

        assertEquals(indicadores(DIA_SEGUINTE, DIA_SEGUINTE, 1, 1, Map.of("CONFIRMADO", 1), 1, 1), resposta);
    }

    @Test
    @DisplayName("Período de dois dias: soma o que foi criado em cada um deles")
    void doisDias() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES + "?dataInicio=" + DIA + "&dataFim=" + DIA_SEGUINTE,
                null, admin.token());

        assertEquals(indicadores(DIA, DIA_SEGUINTE, 2, 2, Map.of("PENDENTE", 1, "CONFIRMADO", 1), 2, 2), resposta);
    }

    @Test
    @DisplayName("Só dataFim: o começo fica aberto e o dia do fim entra inteiro")
    void soDataFim() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES + "?dataFim=" + DIA, null, admin.token());

        assertEquals(indicadores(null, DIA, 1, 1, Map.of("PENDENTE", 1), 1, 1), resposta);
    }

    @Test
    @DisplayName("Só dataInicio: vai daquele dia até agora e deixa de fora o que é anterior")
    void soDataInicio() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES + "?dataInicio=" + DIA_SEGUINTE, null, admin.token());

        assertEquals(indicadores(DIA_SEGUINTE, null, 3, 1,
                Map.of("CONFIRMADO", 1, "CANCELADO", 1, "CONCLUIDO", 3, "REAGENDADO", 1), 2, 1), resposta);
    }

    @Test
    @DisplayName("Período sem nada: tudo zero, ainda com todos os status de agendamento")
    void periodoSemNada() throws Exception {
        JsonNode resposta = esperar(200, "GET", INDICADORES + "?dataInicio=2019-01-01&dataFim=2019-12-31", null,
                admin.token());

        assertEquals(indicadores("2019-01-01", "2019-12-31", 0, 0, Map.of(), 0, 0), resposta);
    }

    @Test
    @DisplayName("dataFim antes de dataInicio: 400 com a mesma mensagem do painel da empresa")
    void periodoInvertido() throws Exception {
        JsonNode erro = esperar(400, "GET", INDICADORES + "?dataInicio=" + DIA_SEGUINTE + "&dataFim=" + DIA, null,
                admin.token());

        assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText());
        assertEquals("A data de fim deve ser igual ou posterior à data de início", erro.get("mensagem").asText());
    }

    // ---------- resposta esperada ----------

    /** O JSON inteiro da resposta. Status que não aparece em porStatus fica com zero. */
    private ObjectNode indicadores(String dataInicio, String dataFim, int clientes, int estudios,
                                   Map<String, Integer> porStatus, int avaliacoes, int verificacoesEmAnalise) {
        ObjectNode esperado = json.createObjectNode();
        esperado.put("dataInicio", dataInicio);
        esperado.put("dataFim", dataFim);
        esperado.putObject("usuarios").put("clientes", clientes).put("estudios", estudios);
        ObjectNode agendamentos = esperado.putObject("agendamentosPorStatus");
        int total = 0;
        for (String status : List.of("PENDENTE", "CONFIRMADO", "CHEGADA_CONFIRMADA", "CANCELADO", "CONCLUIDO",
                "REAGENDADO")) {
            int quantidade = porStatus.getOrDefault(status, 0);
            agendamentos.put(status, quantidade);
            total += quantidade;
        }
        esperado.put("totalAgendamentos", total);
        esperado.put("avaliacoes", avaliacoes);
        esperado.put("verificacoesEmAnalise", verificacoesEmAnalise);
        return esperado;
    }

    // ---------- dados ----------

    /** A API só aceita horários futuros dentro do expediente: agenda para daqui a 3 dias. */
    private String agendar(Conta cliente, int hora) throws Exception {
        return esperar(201, "POST", "/api/agendamentos/cliente/" + cliente.id(), Map.of(
                "empresaId", salao.id(), "servicoId", servico,
                "dataHoraInicio", hoje.plusDays(3).atTime(hora, 0).toString(), "formaPagamento", "DINHEIRO"),
                cliente.token()).get("id").asText();
    }

    /** Atendimento que já aconteceu: agenda no futuro, leva para o passado e conclui. */
    private String concluido(Conta cliente, int hora) throws Exception {
        String id = agendar(cliente, hora);
        jdbc.update("update agendamento set data_hora_inicio = ?, data_hora_fim = ? where id = ?::uuid",
                hoje.minusDays(3).atTime(hora, 0), hoje.minusDays(3).atTime(hora + 1, 0), id);
        esperar(200, "PATCH", "/api/agendamentos/" + id + "/concluir", null, salao.token());
        return id;
    }

    private void avaliar(String lado, String agendamento, Conta quem) throws Exception {
        esperar(201, "POST", "/api/avaliacoes/" + lado, Map.of("agendamentoId", agendamento, "nota", 5), quem.token());
    }

    /** A verificação depende de um serviço externo: a tentativa é gravada direto no banco. */
    private void verificacao(Conta conta, String tipo, String status) {
        jdbc.update("""
                insert into verificacao_identidade (id, usuario_id, tipo_usuario, tipo_documento, status, motivos,
                  versao_consentimento, consentimento_aceito_em, data_criacao, data_atualizacao)
                values (?, ?::uuid, ?, 'CNH', ?, '[]'::jsonb, 'v1', now(), now(), now())
                """, UUID.randomUUID(), conta.id(), tipo, status);
    }

    private void criadaEm(String tabela, String coluna, String id, String quando) {
        int linhas = jdbc.update("update " + tabela + " set data_criacao = ?::timestamp where " + coluna + " = ?::uuid",
                quando, id);
        assertEquals(1, linhas, tabela);
    }

    // ---------- contas ----------

    /** A criação automática do admin é de outra parte do sistema: aqui ele entra direto pelo repositório. */
    private Conta novoAdmin() throws Exception {
        Admin conta = new Admin();
        conta.setNome("Admin");
        conta.setEmail("admin@example.com");
        conta.setSenhaHash(passwordEncoder.encode(SENHA));
        usuarioRepository.save(conta);
        return entrar("admin");
    }

    private Conta novaCliente(String nome, String cpf) throws Exception {
        esperar(201, "POST", "/api/auth/registro/cliente", Map.of(
                "nome", nome, "email", nome + "@example.com", "senha", SENHA, "telefone", "62999990000",
                "cpf", cpf, "dataNascimento", "1995-01-01", "genero", "FEMININO", "endereco", endereco()), null);
        return entrar(nome);
    }

    private Conta novoEstudio(String nome, String campoDoDocumento, String documento, String tipo) throws Exception {
        Map<String, Object> corpo = new HashMap<>(Map.of(
                "nome", nome, "email", nome + "@example.com", "senha", SENHA, "telefone", "62999990001",
                "dataNascimento", "1990-01-01", "descricao", "Cortes", "endereco", endereco(),
                "tipoEstabelecimento", tipo,
                "servicos", List.of(Map.of("nome", "Corte", "preco", "80", "duracao", "60"))));
        corpo.put(campoDoDocumento, documento);
        esperar(201, "POST", "/api/auth/registro/empresa", corpo, null);
        Conta conta = entrar(nome);
        List<Map<String, String>> semana = List.of("SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO", "DOMINGO")
                .stream().map(d -> Map.of("diaSemana", d, "horaInicio", "07:00", "horaFim", "22:00")).toList();
        esperar(200, "PUT", "/api/empresas/" + conta.id() + "/disponibilidade", Map.of("dias", semana), conta.token());
        return conta;
    }

    private Conta entrar(String nome) throws Exception {
        JsonNode login = esperar(200, "POST", "/api/auth/login",
                Map.of("email", nome + "@example.com", "senha", SENHA), null);
        return new Conta(login.get("id").asText(), login.get("token").asText());
    }

    private Map<String, Object> endereco() {
        return Map.of("cep", "74000000", "logradouro", "Rua A", "numero", "1",
                "bairro", "Centro", "cidade", "Goiania", "estado", "GO");
    }

    // ---------- HTTP ----------

    private JsonNode esperar(int status, String metodo, String caminho, Object corpo, String token) throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .header("Content-Type", "application/json")
                .method(metodo, corpo == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corpo)));
        if (token != null) {
            pedido.header("Authorization", "Bearer " + token);
        }
        HttpResponse<String> resposta = http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
        assertEquals(status, resposta.statusCode(), metodo + " " + caminho + " -> " + resposta.body());
        return resposta.body().isBlank() ? json.nullNode() : json.readTree(resposta.body());
    }
}
