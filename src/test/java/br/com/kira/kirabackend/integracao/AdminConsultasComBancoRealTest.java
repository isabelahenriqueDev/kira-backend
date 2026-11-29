package br.com.kira.kirabackend.integracao;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.service.AdminAgendamentoService;
import br.com.kira.kirabackend.service.AdminAvaliacaoService;
import br.com.kira.kirabackend.service.AdminEstudioService;
import br.com.kira.kirabackend.util.KiraTimeZone;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Consultas do admin (agendamentos, avaliações, dados do estúdio e a conversa de um agendamento) de ponta a
 * ponta, com o Postgres de verdade. O cenário é montado uma vez pela API; só as datas são acertadas direto no
 * banco, para as bordas do período. Depois disso os testes só leem, então não dependem da ordem.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class AdminConsultasComBancoRealTest {

    private static final String SENHA = "Senha1234";
    private static final String AGENDAMENTOS = "/api/admin/agendamentos";
    private static final String AVALIACOES = "/api/admin/avaliacoes";
    private static final String ESTUDIOS = "/api/admin/estudios/";
    private static final String CONTA_EXCLUIDA = "Conta excluída";
    private static final String PERIODO_INVERTIDO = "A data de fim deve ser igual ou posterior à data de início";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0};

    private static final String OBSERVACAO = "Alergia a amônia: não usar tintura";
    private static final String PERGUNTA = "Posso levar minha filha?";
    private static final String RESPOSTA = "Pode sim, até amanhã";
    private static final String AGRADECIMENTO = "Obrigada!";

    /** O que nenhuma das consultas pode trazer: e-mail, telefone, CPF e CNPJ das contas do cenário. */
    private static final List<String> DADOS_PESSOAIS = List.of(
            "@example.com", "62999990000", "62999990001",
            "52998224725", "11144477735", "39053344705", "12345678909",
            "11444777000161", "12345678000195", "11222333000181");

    @Container
    private static final PostgreSQLContainer<?> BANCO = new PostgreSQLContainer<>("postgres:16-alpine");

    @TempDir
    private static Path pastaDeArquivos;

    @DynamicPropertySource
    static void configurar(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", BANCO::getJdbcUrl);
        registro.add("spring.datasource.username", BANCO::getUsername);
        registro.add("spring.datasource.password", BANCO::getPassword);
        registro.add("jwt.secret", () -> "segredo-usado-so-neste-teste-".repeat(4));
        registro.add("jwt.refresh-expiration", () -> "604800000");
        registro.add("kira.arquivos.pasta", () -> pastaDeArquivos.toString());
    }

    @LocalServerPort
    private int porta;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AdminAgendamentoService agendamentoService;

    @Autowired
    private AdminAvaliacaoService avaliacaoService;

    @Autowired
    private AdminEstudioService estudioService;

    @MockBean
    private JavaMailSender email;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();
    private final LocalDate hoje = LocalDate.now(KiraTimeZone.DEFAULT);

    private record Conta(String id, String token) {}

    // ---------- cenário, criado uma vez ----------

    private static boolean cenarioPronto;
    private static Conta admin;
    private static Conta ana;
    private static Conta bia;
    /** Cliente que excluiu a conta depois de ser atendida. */
    private static Conta carol;
    /** Estúdio com tudo: serviço ativo e inativo, funcionárias, fotos e avaliações. */
    private static Conta bela;
    /** Estúdio sem funcionárias e sem avaliação de cliente. */
    private static Conta lumi;
    /** Estúdio que excluiu a conta depois de atender. */
    private static Conta saiu;
    /** Autônoma recém-cadastrada: sem serviço, horário, endereço nem atendimento. */
    private static Conta nova;

    // Agendamentos, do atendimento mais antigo (a1) para o mais recente (a8)
    private static String a1;
    private static String a2;
    private static String a3;
    private static String a4;
    private static String a5;
    private static String a6;
    private static String a7;
    private static String a8;

    // Avaliações, da mais antiga (v1) para as mais novas (v4 e v5, no mesmo instante)
    private static String v1;
    private static String v2;
    private static String v3;
    private static String v4;
    private static String v5;

    // Mensagens da conversa do a1, na ordem em que foram gravadas
    private static String pergunta;
    private static String resposta;
    private static String agradecimento;

    @BeforeEach
    void montarCenario() throws Exception {
        if (cenarioPronto) {
            return;
        }
        admin = criarAdmin();
        ana = novaCliente("Ana Souza", "ana", "52998224725");
        bia = novaCliente("Bia Ramos", "bia", "11144477735");
        carol = novaCliente("Carol Dias", "carol", "39053344705");
        bela = novoEstudio("Estúdio Bela", "bela", "11444777000161");
        lumi = novoEstudio("Lumi Studio", "lumi", "12345678000195");
        saiu = novoEstudio("Espaço Fechado", "saiu", "11222333000181");
        nova = novaAutonoma("Nova Autônoma", "nova", "12345678909");

        // Estúdio Bela: um serviço desativado, um com minúscula no nome, três funcionárias (uma desativada) e duas fotos
        String corteDaBela = primeiroServico(bela);
        String escova = novoServico(bela, "Escova", 30, 50);
        chamar("DELETE", "/api/empresas/" + bela.id() + "/servicos/" + escova, null, bela.token(), 204);
        novoServico(bela, "alisamento", 90, 120);
        String biaLima = novaFuncionaria(bela, "Bia Lima");
        String agata = novaFuncionaria(bela, "Ágata");
        String zuleica = novaFuncionaria(bela, "Zuleica");
        chamar("DELETE", "/api/empresas/" + bela.id() + "/funcionarias/" + zuleica, null, bela.token(), 204);
        abrir(bela, "09:00", "13:00");
        enviarFoto(bela);
        enviarFoto(bela);

        String corteDaLumi = primeiroServico(lumi);
        abrir(lumi, "08:00", "20:00");
        novaFuncionaria(saiu, "Dora");
        abrir(saiu, "08:00", "20:00");

        // Cada agendamento nasce no mesmo horário futuro e vai para a data do cenário logo em seguida
        a1 = agendar(ana, bela, corteDaBela, biaLima, "DINHEIRO", OBSERVACAO);
        mover(a1, LocalDateTime.of(2026, 3, 10, 9, 0));
        chamar("PATCH", "/api/agendamentos/" + a1 + "/concluir", Map.of("formaPagamento", "PIX"), bela.token(), 200);

        // Borda do período: o último instante do dia 10 e o primeiro do dia 11
        a2 = agendar(ana, bela, corteDaBela, biaLima, "DINHEIRO", null);
        chamar("PATCH", "/api/agendamentos/" + a2 + "/confirmar", null, bela.token(), 200);
        mover(a2, LocalDateTime.of(2026, 3, 10, 23, 59, 59, 999_999_000));
        a3 = agendar(bia, bela, corteDaBela, agata, "DINHEIRO", null);
        mover(a3, LocalDateTime.of(2026, 3, 11, 0, 0));

        // Dois atendimentos no mesmo instante: a ordem entre eles é a do id
        a4 = agendar(bia, lumi, corteDaLumi, null, null, null);
        mover(a4, LocalDateTime.of(2026, 3, 12, 14, 0));
        chamar("PATCH", "/api/agendamentos/" + a4 + "/cancelar/empresa", null, lumi.token(), 200);
        a5 = agendar(ana, lumi, corteDaLumi, null, "DINHEIRO", null);
        mover(a5, LocalDateTime.of(2026, 3, 12, 14, 0));
        chamar("PATCH", "/api/agendamentos/" + a5 + "/concluir", null, lumi.token(), 200);
        // O a5 vira "agendamento antigo" (sem valor gravado) e o preço do serviço muda depois dos dois
        jdbc.update("update agendamento set valor = null where id = ?::uuid", a5);
        chamar("PUT", "/api/empresas/" + lumi.id() + "/servicos/" + corteDaLumi,
                Map.of("nome", "Corte", "duracaoMinutos", 60, "preco", 95), lumi.token(), 200);

        a6 = agendar(carol, bela, corteDaBela, biaLima, "CARTAO_CREDITO", null);
        mover(a6, LocalDateTime.of(2026, 3, 20, 10, 0));
        chamar("PATCH", "/api/agendamentos/" + a6 + "/concluir", null, bela.token(), 200);
        a7 = agendar(bia, saiu, primeiroServico(saiu), null, "DINHEIRO", null);
        mover(a7, LocalDateTime.of(2026, 3, 21, 10, 0));
        chamar("PATCH", "/api/agendamentos/" + a7 + "/concluir", null, saiu.token(), 200);
        a8 = agendar(ana, bela, corteDaBela, biaLima, "DINHEIRO", null);
        chamar("PATCH", "/api/agendamentos/" + a8 + "/reagendar/empresa",
                Map.of("novaDataHoraInicio", hoje.plusDays(4) + "T11:00:00"), bela.token(), 200);
        mover(a8, LocalDateTime.of(2026, 3, 25, 16, 0));

        // Avaliações: as datas de criação vão para abril, longe do mês dos atendimentos (março)
        v1 = avaliar("cliente", ana, a1, 5, "Ótimo atendimento");
        criadaEm(v1, LocalDateTime.of(2026, 4, 5, 23, 59, 59, 999_999_000));
        v2 = avaliar("empresa", bela, a1, 4, null);
        criadaEm(v2, LocalDateTime.of(2026, 4, 6, 0, 0));
        v3 = avaliar("empresa", lumi, a5, 1, "Não apareceu no horário");
        criadaEm(v3, LocalDateTime.of(2026, 4, 8, 12, 0));
        v4 = avaliar("cliente", carol, a6, 2, "Atrasou meia hora");
        criadaEm(v4, LocalDateTime.of(2026, 4, 10, 9, 0));
        v5 = avaliar("cliente", bia, a7, 3, null);
        criadaEm(v5, LocalDateTime.of(2026, 4, 10, 9, 0));

        // Conversa do a1. As datas de envio são trocadas no banco para a ordem certa não ser a da gravação
        pergunta = enviarMensagem(ana, a1, PERGUNTA);
        resposta = enviarMensagem(bela, a1, RESPOSTA);
        agradecimento = enviarMensagem(ana, a1, AGRADECIMENTO);
        enviadaEm(pergunta, LocalDateTime.of(2026, 3, 9, 18, 10));
        enviadaEm(resposta, LocalDateTime.of(2026, 3, 9, 18, 0));
        enviadaEm(agradecimento, LocalDateTime.of(2026, 3, 9, 18, 5));
        enviarMensagem(carol, a6, "Cheguei, estou na recepção");

        // Por último, as duas contas que se excluem (LGPD): o histórico fica, com o nome trocado
        chamar("DELETE", "/api/perfil", Map.of("senha", SENHA), carol.token(), 204);
        chamar("DELETE", "/api/perfil", Map.of("senha", SENHA), saiu.token(), 204);
        cenarioPronto = true;
    }

    // ---------- agendamentos ----------

    @Test
    @DisplayName("Agendamentos sem filtro: todos, do atendimento mais recente para o mais antigo, com o id no desempate")
    void agendamentosNaOrdem() throws Exception {
        JsonNode pagina = get(AGENDAMENTOS, admin.token());

        List<String> esperados = new ArrayList<>(List.of(a8, a7, a6));
        esperados.addAll(emOrdemDeId(a4, a5));
        esperados.addAll(List.of(a3, a2, a1));
        assertEquals(esperados, ids(pagina));
        assertEquals(8, pagina.get("totalItens").asInt());
        assertEquals(1, pagina.get("totalPaginas").asInt());
        assertEquals(0, pagina.get("pagina").asInt());
        assertEquals(20, pagina.get("tamanho").asInt());
    }

    @Test
    @DisplayName("Agendamento na lista: status, horários, valor, pagamento, cliente, estúdio, serviço e funcionária")
    void agendamentoCompleto() throws Exception {
        JsonNode item = item(get(AGENDAMENTOS, admin.token()), a1);

        assertEquals("CONCLUIDO", item.get("status").asText());
        assertEquals("2026-03-10T09:00:00", item.get("dataHoraInicio").asText());
        assertEquals("2026-03-10T10:00:00", item.get("dataHoraFim").asText());
        assertEquals(0, new BigDecimal("80.00").compareTo(item.get("valor").decimalValue()));
        assertEquals("PIX", item.get("formaPagamento").asText());
        assertEquals(ana.id(), item.get("cliente").get("id").asText());
        assertEquals("Ana Souza", item.get("cliente").get("nome").asText());
        assertEquals(bela.id(), item.get("estudio").get("id").asText());
        assertEquals("Estúdio Bela", item.get("estudio").get("nome").asText());
        assertEquals("Corte", item.get("servico").asText());
        assertEquals("Bia Lima", item.get("funcionaria").asText());
        // A data de criação é a do registro, e não a do atendimento
        assertEquals(jdbc.queryForObject("select data_criacao from agendamento where id = ?::uuid",
                LocalDateTime.class, a1), LocalDateTime.parse(item.get("dataCriacao").asText()));
        assertEquals(Set.of("id", "status", "dataHoraInicio", "dataHoraFim", "valor", "formaPagamento", "cliente",
                "estudio", "servico", "funcionaria", "dataCriacao"), campos(item));
        assertEquals(Set.of("id", "nome"), campos(item.get("cliente")));
        assertEquals(Set.of("id", "nome"), campos(item.get("estudio")));
    }

    @Test
    @DisplayName("Agendamento sem funcionária e sem forma de pagamento: os dois campos vêm nulos")
    void agendamentoSemFuncionariaNemPagamento() throws Exception {
        JsonNode item = item(get(AGENDAMENTOS, admin.token()), a4);

        assertTrue(item.has("funcionaria") && item.get("funcionaria").isNull(), item.toString());
        assertTrue(item.has("formaPagamento") && item.get("formaPagamento").isNull(), item.toString());
        assertEquals("CANCELADO", item.get("status").asText());
    }

    @Test
    @DisplayName("Valor: fica o combinado no agendamento mesmo depois de o preço mudar; sem valor gravado, o preço atual")
    void valorDoAgendamento() throws Exception {
        JsonNode pagina = get(AGENDAMENTOS + "?usuarioId=" + lumi.id(), admin.token());

        assertEquals(0, new BigDecimal("80.00").compareTo(item(pagina, a4).get("valor").decimalValue()));
        assertEquals(0, new BigDecimal("95.00").compareTo(item(pagina, a5).get("valor").decimalValue()));
    }

    @Test
    @DisplayName("Filtro de status: cada status traz só os seus, e status sem agendamento traz lista vazia")
    void agendamentosPorStatus() throws Exception {
        assertItens(get(AGENDAMENTOS + "?status=CONCLUIDO", admin.token()), a1, a5, a6, a7);
        assertItens(get(AGENDAMENTOS + "?status=CONFIRMADO", admin.token()), a2);
        assertItens(get(AGENDAMENTOS + "?status=PENDENTE", admin.token()), a3);
        assertItens(get(AGENDAMENTOS + "?status=CANCELADO", admin.token()), a4);
        assertItens(get(AGENDAMENTOS + "?status=REAGENDADO", admin.token()), a8);
        assertItens(get(AGENDAMENTOS + "?status=CHEGADA_CONFIRMADA", admin.token()));
    }

    @Test
    @DisplayName("Período, borda do fim: o último instante do dia de dataFim entra, o primeiro do dia seguinte não")
    void agendamentosAteODiaDoFim() throws Exception {
        assertItens(get(AGENDAMENTOS + "?dataFim=2026-03-10", admin.token()), a1, a2);
    }

    @Test
    @DisplayName("Período, borda do início: o primeiro instante do dia de dataInicio entra, o último da véspera não")
    void agendamentosAPartirDoDiaDoInicio() throws Exception {
        assertItens(get(AGENDAMENTOS + "?dataInicio=2026-03-11", admin.token()), a3, a4, a5, a6, a7, a8);
    }

    @Test
    @DisplayName("Período com as duas datas: só os atendimentos entre elas; no mesmo dia, o dia inteiro")
    void agendamentosEntreDuasDatas() throws Exception {
        assertItens(get(AGENDAMENTOS + "?dataInicio=2026-03-11&dataFim=2026-03-12", admin.token()), a3, a4, a5);
        assertItens(get(AGENDAMENTOS + "?dataInicio=2026-03-10&dataFim=2026-03-10", admin.token()), a1, a2);
        assertItens(get(AGENDAMENTOS + "?dataInicio=2026-03-13&dataFim=2026-03-19", admin.token()));
    }

    @Test
    @DisplayName("O período dos agendamentos vale pelo dia do atendimento: o dia em que foram criados (hoje) não traz nada")
    void agendamentosPeloDiaDoAtendimento() throws Exception {
        assertItens(get(AGENDAMENTOS + "?dataInicio=" + hoje + "&dataFim=" + hoje, admin.token()));
        assertItens(get(AGENDAMENTOS + "?dataInicio=2026-03-01&dataFim=2026-03-31", admin.token()),
                a1, a2, a3, a4, a5, a6, a7, a8);
    }

    @Test
    @DisplayName("Filtro de conta: usuarioId de cliente traz os agendamentos em que ela é a cliente")
    void agendamentosDaCliente() throws Exception {
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + ana.id(), admin.token()), a1, a2, a5, a8);
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + bia.id(), admin.token()), a3, a4, a7);
    }

    @Test
    @DisplayName("Filtro de conta: usuarioId de estúdio traz os agendamentos em que ele é o estúdio")
    void agendamentosDoEstudio() throws Exception {
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + bela.id(), admin.token()), a1, a2, a3, a6, a8);
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + lumi.id(), admin.token()), a4, a5);
    }

    @Test
    @DisplayName("Filtro de conta sem agendamento (o admin, a autônoma nova ou um id que não existe): lista vazia")
    void agendamentosDeContaSemNenhum() throws Exception {
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + admin.id(), admin.token()));
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + nova.id(), admin.token()));
        assertItens(get(AGENDAMENTOS + "?usuarioId=" + UUID.randomUUID(), admin.token()));
    }

    @Test
    @DisplayName("Conta excluída continua na lista de agendamentos, com o nome que ficou gravado")
    void agendamentosDeContaExcluida() throws Exception {
        JsonNode daCliente = get(AGENDAMENTOS + "?usuarioId=" + carol.id(), admin.token());
        JsonNode doEstudio = get(AGENDAMENTOS + "?usuarioId=" + saiu.id(), admin.token());

        assertItens(daCliente, a6);
        assertEquals(CONTA_EXCLUIDA, item(daCliente, a6).get("cliente").get("nome").asText());
        assertEquals("Estúdio Bela", item(daCliente, a6).get("estudio").get("nome").asText());
        assertItens(doEstudio, a7);
        assertEquals(CONTA_EXCLUIDA, item(doEstudio, a7).get("estudio").get("nome").asText());
        assertEquals("Bia Ramos", item(doEstudio, a7).get("cliente").get("nome").asText());
        // A funcionária foi desativada na exclusão, mas o atendimento continua mostrando quem atendeu
        assertEquals("Dora", item(doEstudio, a7).get("funcionaria").asText());
    }

    @Test
    @DisplayName("Filtros combinados nos agendamentos: status, conta e período valem juntos")
    void agendamentosComFiltrosCombinados() throws Exception {
        assertItens(get(AGENDAMENTOS + "?status=CONCLUIDO&usuarioId=" + bela.id(), admin.token()), a1, a6);
        assertItens(get(AGENDAMENTOS + "?status=CONCLUIDO&dataInicio=2026-03-15&usuarioId=" + bela.id(),
                admin.token()), a6);
        assertItens(get(AGENDAMENTOS + "?status=CONCLUIDO&dataInicio=2026-03-11&dataFim=2026-03-31&usuarioId="
                + ana.id(), admin.token()), a5);
        assertItens(get(AGENDAMENTOS + "?status=PENDENTE&usuarioId=" + ana.id(), admin.token()));
    }

    @Test
    @DisplayName("Paginação dos agendamentos: as páginas não repetem nem pulam, os totais batem e além do fim vem vazio")
    void agendamentosPaginados() throws Exception {
        List<String> todos = ids(get(AGENDAMENTOS + "?tamanho=100", admin.token()));

        List<String> juntando = new ArrayList<>();
        for (int pagina = 0; pagina < 3; pagina++) {
            JsonNode resposta = get(AGENDAMENTOS + "?tamanho=3&pagina=" + pagina, admin.token());
            assertEquals(pagina == 2 ? 2 : 3, resposta.get("itens").size(), "itens da página " + pagina);
            assertEquals(pagina, resposta.get("pagina").asInt());
            assertEquals(3, resposta.get("tamanho").asInt());
            assertEquals(8, resposta.get("totalItens").asInt());
            assertEquals(3, resposta.get("totalPaginas").asInt());
            juntando.addAll(ids(resposta));
        }
        assertEquals(8, todos.size());
        assertEquals(todos, juntando);

        JsonNode alemDoFim = get(AGENDAMENTOS + "?tamanho=3&pagina=3", admin.token());
        assertEquals(0, alemDoFim.get("itens").size());
        assertEquals(8, alemDoFim.get("totalItens").asInt());
        assertEquals(3, alemDoFim.get("totalPaginas").asInt());
    }

    @Test
    @DisplayName("Paginação com filtro: o total e as páginas contam só o que o filtro traz")
    void agendamentosPaginadosComFiltro() throws Exception {
        JsonNode primeira = get(AGENDAMENTOS + "?status=CONCLUIDO&tamanho=3&pagina=0", admin.token());
        JsonNode segunda = get(AGENDAMENTOS + "?status=CONCLUIDO&tamanho=3&pagina=1", admin.token());

        assertEquals(List.of(a7, a6, a5), ids(primeira));
        assertEquals(List.of(a1), ids(segunda));
        assertEquals(4, primeira.get("totalItens").asInt());
        assertEquals(2, primeira.get("totalPaginas").asInt());
    }

    @Test
    @DisplayName("JSON cru dos agendamentos: sem as observações da cliente, e-mail, telefone, documento ou comissão")
    void agendamentosSemDadosSensiveis() throws Exception {
        String corpo = cru(AGENDAMENTOS + "?tamanho=100");

        assertTrue(corpo.contains("\"valor\":80.00"), corpo);
        assertEquals(1, jdbc.queryForObject("select count(*) from agendamento where observacoes = ?",
                Integer.class, OBSERVACAO), "a observação está no banco");
        assertSemDadosSensiveis(corpo, "observac", "Alergia", "amônia");
    }

    // ---------- avaliações ----------

    @Test
    @DisplayName("Avaliações sem filtro: todas, da mais nova para a mais antiga, com o id no desempate")
    void avaliacoesNaOrdem() throws Exception {
        JsonNode pagina = get(AVALIACOES, admin.token());

        List<String> esperadas = new ArrayList<>(emOrdemDeId(v4, v5));
        esperadas.addAll(List.of(v3, v2, v1));
        assertEquals(esperadas, ids(pagina));
        assertEquals(5, pagina.get("totalItens").asInt());
        assertEquals(1, pagina.get("totalPaginas").asInt());
    }

    @Test
    @DisplayName("Avaliação na lista: nota, comentário, quem avaliou, cliente, estúdio, agendamento e data")
    void avaliacaoCompleta() throws Exception {
        JsonNode item = item(get(AVALIACOES, admin.token()), v1);

        assertEquals(5, item.get("nota").asInt());
        assertEquals("Ótimo atendimento", item.get("comentario").asText());
        assertEquals("CLIENTE", item.get("tipoAvaliador").asText());
        assertEquals(ana.id(), item.get("cliente").get("id").asText());
        assertEquals("Ana Souza", item.get("cliente").get("nome").asText());
        assertEquals(bela.id(), item.get("estudio").get("id").asText());
        assertEquals("Estúdio Bela", item.get("estudio").get("nome").asText());
        assertEquals(a1, item.get("agendamentoId").asText());
        assertEquals("2026-04-05T23:59:59.999999", item.get("dataCriacao").asText());
        assertEquals(Set.of("id", "nota", "comentario", "tipoAvaliador", "cliente", "estudio", "agendamentoId",
                "dataCriacao"), campos(item));
    }

    @Test
    @DisplayName("Avaliação feita pelo estúdio, sem comentário: tipoAvaliador EMPRESA e comentário nulo")
    void avaliacaoDoEstudioSemComentario() throws Exception {
        JsonNode item = item(get(AVALIACOES, admin.token()), v2);

        assertEquals("EMPRESA", item.get("tipoAvaliador").asText());
        assertEquals(4, item.get("nota").asInt());
        assertTrue(item.has("comentario") && item.get("comentario").isNull(), item.toString());
        assertEquals("Ana Souza", item.get("cliente").get("nome").asText());
    }

    @Test
    @DisplayName("Filtro de quem avaliou: CLIENTE traz as feitas por clientes e EMPRESA as feitas por estúdios")
    void avaliacoesPorTipoAvaliador() throws Exception {
        assertItens(get(AVALIACOES + "?tipoAvaliador=CLIENTE", admin.token()), v1, v4, v5);
        assertItens(get(AVALIACOES + "?tipoAvaliador=EMPRESA", admin.token()), v2, v3);
    }

    @Test
    @DisplayName("Filtro de nota: exata, de 1 a 5")
    void avaliacoesPorNota() throws Exception {
        assertItens(get(AVALIACOES + "?nota=1", admin.token()), v3);
        assertItens(get(AVALIACOES + "?nota=2", admin.token()), v4);
        assertItens(get(AVALIACOES + "?nota=3", admin.token()), v5);
        assertItens(get(AVALIACOES + "?nota=4", admin.token()), v2);
        assertItens(get(AVALIACOES + "?nota=5", admin.token()), v1);
    }

    @Test
    @DisplayName("Período das avaliações, bordas: o último instante do dia de dataFim entra, o primeiro do seguinte não")
    void avaliacoesNasBordasDoPeriodo() throws Exception {
        assertItens(get(AVALIACOES + "?dataFim=2026-04-05", admin.token()), v1);
        assertItens(get(AVALIACOES + "?dataInicio=2026-04-06", admin.token()), v2, v3, v4, v5);
        assertItens(get(AVALIACOES + "?dataInicio=2026-04-06&dataFim=2026-04-06", admin.token()), v2);
        assertItens(get(AVALIACOES + "?dataInicio=2026-04-05&dataFim=2026-04-08", admin.token()), v1, v2, v3);
    }

    @Test
    @DisplayName("O período das avaliações vale pela data em que foram feitas: o mês dos atendimentos não traz nada")
    void avaliacoesPelaDataDeCriacao() throws Exception {
        assertItens(get(AVALIACOES + "?dataInicio=2026-03-01&dataFim=2026-03-31", admin.token()));
        assertItens(get(AVALIACOES + "?dataInicio=2026-04-01&dataFim=2026-04-30", admin.token()), v1, v2, v3, v4, v5);
    }

    @Test
    @DisplayName("Filtro de conta nas avaliações: usuarioId de cliente traz as que ela fez e as que recebeu")
    void avaliacoesDaCliente() throws Exception {
        assertItens(get(AVALIACOES + "?usuarioId=" + ana.id(), admin.token()), v1, v2, v3);
        assertItens(get(AVALIACOES + "?usuarioId=" + bia.id(), admin.token()), v5);
    }

    @Test
    @DisplayName("Filtro de conta nas avaliações: usuarioId de estúdio traz as que ele recebeu e as que fez")
    void avaliacoesDoEstudio() throws Exception {
        assertItens(get(AVALIACOES + "?usuarioId=" + bela.id(), admin.token()), v1, v2, v4);
        assertItens(get(AVALIACOES + "?usuarioId=" + lumi.id(), admin.token()), v3);
        assertItens(get(AVALIACOES + "?usuarioId=" + nova.id(), admin.token()));
    }

    @Test
    @DisplayName("Conta excluída continua na lista de avaliações, com o nome que ficou gravado")
    void avaliacoesDeContaExcluida() throws Exception {
        JsonNode daCliente = get(AVALIACOES + "?usuarioId=" + carol.id(), admin.token());
        JsonNode doEstudio = get(AVALIACOES + "?usuarioId=" + saiu.id(), admin.token());

        assertItens(daCliente, v4);
        assertEquals(CONTA_EXCLUIDA, item(daCliente, v4).get("cliente").get("nome").asText());
        assertEquals("Atrasou meia hora", item(daCliente, v4).get("comentario").asText());
        assertItens(doEstudio, v5);
        assertEquals(CONTA_EXCLUIDA, item(doEstudio, v5).get("estudio").get("nome").asText());
    }

    @Test
    @DisplayName("Filtros combinados nas avaliações: quem avaliou, nota, conta e período valem juntos")
    void avaliacoesComFiltrosCombinados() throws Exception {
        assertItens(get(AVALIACOES + "?tipoAvaliador=CLIENTE&usuarioId=" + bela.id(), admin.token()), v1, v4);
        assertItens(get(AVALIACOES + "?tipoAvaliador=CLIENTE&nota=2&usuarioId=" + bela.id(), admin.token()), v4);
        assertItens(get(AVALIACOES + "?tipoAvaliador=EMPRESA&dataInicio=2026-04-07&usuarioId=" + ana.id(),
                admin.token()), v3);
        assertItens(get(AVALIACOES + "?tipoAvaliador=EMPRESA&nota=5", admin.token()));
    }

    @Test
    @DisplayName("Paginação das avaliações: as páginas não repetem nem pulam, os totais batem e além do fim vem vazio")
    void avaliacoesPaginadas() throws Exception {
        List<String> todas = ids(get(AVALIACOES + "?tamanho=100", admin.token()));

        List<String> juntando = new ArrayList<>();
        for (int pagina = 0; pagina < 3; pagina++) {
            JsonNode resposta = get(AVALIACOES + "?tamanho=2&pagina=" + pagina, admin.token());
            assertEquals(pagina == 2 ? 1 : 2, resposta.get("itens").size(), "itens da página " + pagina);
            assertEquals(5, resposta.get("totalItens").asInt());
            assertEquals(3, resposta.get("totalPaginas").asInt());
            juntando.addAll(ids(resposta));
        }
        assertEquals(5, todas.size());
        assertEquals(todas, juntando);

        JsonNode alemDoFim = get(AVALIACOES + "?tamanho=2&pagina=7", admin.token());
        assertEquals(0, alemDoFim.get("itens").size());
        assertEquals(5, alemDoFim.get("totalItens").asInt());
        assertEquals(3, alemDoFim.get("totalPaginas").asInt());
    }

    @Test
    @DisplayName("JSON cru das avaliações: sem e-mail, telefone, documento, comissão ou observações do agendamento")
    void avaliacoesSemDadosSensiveis() throws Exception {
        String corpo = cru(AVALIACOES + "?tamanho=100");

        assertTrue(corpo.contains("Atrasou meia hora"), corpo);
        assertSemDadosSensiveis(corpo, "observac", "Alergia");
    }

    // ---------- dados do estúdio ----------

    @Test
    @DisplayName("Estúdio: dados próprios, do endereço só cidade e estado, e a quantidade de fotos do portfólio")
    void estudioDadosProprios() throws Exception {
        JsonNode estudio = get(ESTUDIOS + bela.id(), admin.token());

        assertEquals(bela.id(), estudio.get("id").asText());
        assertEquals("Estúdio Bela", estudio.get("nome").asText());
        assertEquals("ESTABELECIMENTO", estudio.get("tipoEstabelecimento").asText());
        assertEquals("Cortes e escovas", estudio.get("descricao").asText());
        assertEquals("Cabelo, Unhas", estudio.get("especialidades").asText());
        assertEquals("Goiania", estudio.get("cidade").asText());
        assertEquals("GO", estudio.get("estado").asText());
        assertEquals(2, estudio.get("fotosPortfolio").asInt());
        assertEquals(Set.of("id", "nome", "tipoEstabelecimento", "descricao", "especialidades", "cidade", "estado",
                "notaMedia", "totalAvaliacoes", "fotosPortfolio", "servicos", "funcionarias", "horarios"),
                campos(estudio));
    }

    @Test
    @DisplayName("Estúdio com avaliações: a nota média e o total contam só as feitas por clientes, como na vitrine")
    void estudioComAvaliacoes() throws Exception {
        JsonNode estudio = get(ESTUDIOS + bela.id(), admin.token());

        // Clientes deram 5 e 2. O 4 que o estúdio deu para a cliente não entra (com ele, a média seria 3,67)
        assertEquals(3.5, estudio.get("notaMedia").asDouble());
        assertEquals(2, estudio.get("totalAvaliacoes").asInt());
        assertEquals(estudio.get("notaMedia").asDouble(),
                get("/api/studios/" + bela.id(), null).get("mediaAvaliacoes").asDouble());
    }

    @Test
    @DisplayName("Estúdio só com avaliação feita por ele mesmo: nota média nula e total zero")
    void estudioSemAvaliacaoDeCliente() throws Exception {
        JsonNode estudio = get(ESTUDIOS + lumi.id(), admin.token());

        assertTrue(estudio.has("notaMedia") && estudio.get("notaMedia").isNull(), estudio.toString());
        assertEquals(0, estudio.get("totalAvaliacoes").asInt());
        assertEquals(0, estudio.get("fotosPortfolio").asInt());
    }

    @Test
    @DisplayName("Serviços do estúdio: ativos e inativos, em ordem de nome, com categoria, preço e duração")
    void estudioServicos() throws Exception {
        JsonNode servicos = get(ESTUDIOS + bela.id(), admin.token()).get("servicos");

        assertEquals(List.of("alisamento", "Corte", "Escova"), textos(servicos, "nome"));
        assertEquals(List.of("true", "true", "false"), textos(servicos, "ativo"));
        JsonNode corte = servicos.get(1);
        assertEquals("CABELO", corte.get("categoria").asText());
        assertEquals(0, new BigDecimal("80.00").compareTo(corte.get("preco").decimalValue()));
        assertEquals(60, corte.get("duracaoMinutos").asInt());
        assertEquals(Set.of("id", "nome", "categoria", "preco", "duracaoMinutos", "ativo"), campos(corte));
    }

    @Test
    @DisplayName("Funcionárias do estúdio: ativas e inativas, em ordem de nome (com acento), só id, nome e situação")
    void estudioFuncionarias() throws Exception {
        JsonNode funcionarias = get(ESTUDIOS + bela.id(), admin.token()).get("funcionarias");

        assertEquals(List.of("Ágata", "Bia Lima", "Zuleica"), textos(funcionarias, "nome"));
        assertEquals(List.of("true", "true", "false"), textos(funcionarias, "ativo"));
        assertEquals(Set.of("id", "nome", "ativo"), campos(funcionarias.get(0)));
    }

    @Test
    @DisplayName("Horários do estúdio: na ordem da semana (domingo primeiro), com abertura e fechamento de cada dia")
    void estudioHorarios() throws Exception {
        JsonNode horarios = get(ESTUDIOS + bela.id(), admin.token()).get("horarios");

        assertEquals(List.of("DOMINGO", "SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO"),
                textos(horarios, "diaSemana"));
        assertEquals("09:00:00", horarios.get(0).get("horaInicio").asText());
        assertEquals("13:00:00", horarios.get(0).get("horaFim").asText());
        assertEquals("08:00:00", horarios.get(1).get("horaInicio").asText());
        assertEquals("20:00:00", horarios.get(1).get("horaFim").asText());
        assertEquals(Set.of("diaSemana", "horaInicio", "horaFim"), campos(horarios.get(0)));
    }

    @Test
    @DisplayName("Estúdio sem funcionárias: lista vazia, e o serviço aparece com o preço atual")
    void estudioSemFuncionarias() throws Exception {
        JsonNode estudio = get(ESTUDIOS + lumi.id(), admin.token());

        assertEquals(0, estudio.get("funcionarias").size());
        assertEquals(List.of("Corte"), textos(estudio.get("servicos"), "nome"));
        assertEquals(0, new BigDecimal("95.00").compareTo(estudio.get("servicos").get(0).get("preco").decimalValue()));
    }

    @Test
    @DisplayName("Autônoma recém-cadastrada: sem endereço, serviço, funcionária, horário, foto nem avaliação")
    void estudioRecemCadastrado() throws Exception {
        JsonNode estudio = get(ESTUDIOS + nova.id(), admin.token());

        assertEquals("Nova Autônoma", estudio.get("nome").asText());
        assertEquals("AUTONOMA", estudio.get("tipoEstabelecimento").asText());
        assertTrue(estudio.get("cidade").isNull() && estudio.get("estado").isNull(), estudio.toString());
        assertTrue(estudio.get("especialidades").isNull(), estudio.toString());
        assertTrue(estudio.get("notaMedia").isNull(), estudio.toString());
        assertEquals(0, estudio.get("totalAvaliacoes").asInt());
        assertEquals(0, estudio.get("fotosPortfolio").asInt());
        assertEquals(0, estudio.get("servicos").size());
        assertEquals(0, estudio.get("funcionarias").size());
        assertEquals(0, estudio.get("horarios").size());
    }

    @Test
    @DisplayName("Estúdio excluído: responde com o que restou, com os serviços e as funcionárias inativos")
    void estudioExcluido() throws Exception {
        JsonNode estudio = get(ESTUDIOS + saiu.id(), admin.token());

        assertEquals(CONTA_EXCLUIDA, estudio.get("nome").asText());
        assertTrue(estudio.get("descricao").isNull(), estudio.toString());
        assertTrue(estudio.get("cidade").isNull() && estudio.get("estado").isNull(), estudio.toString());
        assertEquals(List.of("Corte"), textos(estudio.get("servicos"), "nome"));
        assertEquals(List.of("false"), textos(estudio.get("servicos"), "ativo"));
        assertEquals(List.of("Dora"), textos(estudio.get("funcionarias"), "nome"));
        assertEquals(List.of("false"), textos(estudio.get("funcionarias"), "ativo"));
        // A avaliação que a cliente fez antes da exclusão continua contando
        assertEquals(3.0, estudio.get("notaMedia").asDouble());
        assertEquals(1, estudio.get("totalAvaliacoes").asInt());
        // A vitrine já não mostra o estúdio; só o admin vê o que restou
        chamar("GET", "/api/studios/" + saiu.id(), null, null, 404);
    }

    @Test
    @DisplayName("Id de cliente, de admin ou que não existe em /estudios/{id}: 404 de estúdio não encontrado")
    void estudioNaoEncontrado() throws Exception {
        for (String id : List.of(ana.id(), carol.id(), admin.id(), UUID.randomUUID().toString())) {
            JsonNode erro = chamar("GET", ESTUDIOS + id, null, admin.token(), 404);

            assertEquals("RECURSO_NAO_ENCONTRADO", erro.get("erro").asText());
            assertEquals("Estúdio não encontrado", erro.get("mensagem").asText());
            assertEquals(ESTUDIOS + id, erro.get("path").asText());
        }
    }

    @Test
    @DisplayName("JSON cru do estúdio: sem a comissão das funcionárias, documento, e-mail, telefone ou endereço completo")
    void estudioSemDadosSensiveis() throws Exception {
        String corpo = cru(ESTUDIOS + bela.id());

        assertEquals(3, jdbc.queryForObject(
                "select count(*) from funcionaria where empresa_id = ?::uuid and comissao_percentual = 35",
                Integer.class, bela.id()), "a comissão está no banco");
        assertSemDadosSensiveis(corpo, "logradouro", "Rua A", "bairro", "Centro", "74000000", "nascimento",
                "latitude", "fotoUrl");
        assertSemDadosSensiveis(cru(ESTUDIOS + nova.id()));
    }

    // ---------- conversa de um agendamento ----------

    @Test
    @DisplayName("Conversa: o admin lê as mensagens da mais antiga para a mais nova, no formato que o app recebe")
    void conversaEmOrdem() throws Exception {
        JsonNode conversa = get(AGENDAMENTOS + "/" + a1 + "/mensagens", admin.token());

        // A ordem é a da data de envio, e não a da gravação (pergunta, resposta, agradecimento)
        assertEquals(List.of(resposta, agradecimento, pergunta), textos(conversa, "id"));
        assertEquals(List.of(RESPOSTA, AGRADECIMENTO, PERGUNTA), textos(conversa, "conteudo"));
        JsonNode primeira = conversa.get(0);
        assertEquals(a1, primeira.get("agendamentoId").asText());
        assertEquals(bela.id(), primeira.get("remetenteId").asText());
        assertEquals("Estúdio Bela", primeira.get("nomeRemetente").asText());
        assertFalse(primeira.get("lida").asBoolean());
        assertEquals("2026-03-09T18:00:00", primeira.get("dataEnvio").asText());
        assertEquals(Set.of("id", "agendamentoId", "remetenteId", "nomeRemetente", "conteudo", "lida", "dataEnvio"),
                campos(primeira));
    }

    @Test
    @DisplayName("Conversa: agendamento sem mensagens responde lista vazia")
    void conversaVazia() throws Exception {
        JsonNode conversa = get(AGENDAMENTOS + "/" + a5 + "/mensagens", admin.token());

        assertTrue(conversa.isArray());
        assertEquals(0, conversa.size());
    }

    @Test
    @DisplayName("Conversa: agendamento que não existe responde 404")
    void conversaDeAgendamentoInexistente() throws Exception {
        String caminho = AGENDAMENTOS + "/" + UUID.randomUUID() + "/mensagens";

        JsonNode erro = chamar("GET", caminho, null, admin.token(), 404);

        assertEquals("RECURSO_NAO_ENCONTRADO", erro.get("erro").asText());
        assertEquals("Agendamento não encontrado", erro.get("mensagem").asText());
        assertEquals(caminho, erro.get("path").asText());
    }

    @Test
    @DisplayName("Conversa de quem excluiu a conta: a mensagem continua lá, com o nome que ficou gravado")
    void conversaDeContaExcluida() throws Exception {
        JsonNode conversa = get(AGENDAMENTOS + "/" + a6 + "/mensagens", admin.token());

        assertEquals(1, conversa.size());
        assertEquals(carol.id(), conversa.get(0).get("remetenteId").asText());
        assertEquals(CONTA_EXCLUIDA, conversa.get(0).get("nomeRemetente").asText());
    }

    @Test
    @DisplayName("Ler a conversa não muda nada: as mensagens continuam não lidas e a contagem de quem recebeu é a mesma")
    void lerAConversaNaoMarcaComoLida() throws Exception {
        String consulta = "select id, lida, conteudo, data_envio from mensagem order by id";
        List<Map<String, Object>> antes = jdbc.queryForList(consulta);
        assertEquals(2, naoLidas(bela, a1), "o estúdio ainda não leu as duas mensagens da cliente");
        assertEquals(1, naoLidas(ana, a1), "a cliente ainda não leu a resposta do estúdio");

        JsonNode conversa = get(AGENDAMENTOS + "/" + a1 + "/mensagens", admin.token());
        get(AGENDAMENTOS + "/" + a1 + "/mensagens", admin.token());

        assertEquals(List.of("false", "false", "false"), textos(conversa, "lida"));
        assertEquals(antes, jdbc.queryForList(consulta));
        assertEquals(0, jdbc.queryForObject(
                "select count(*) from mensagem where agendamento_id = ?::uuid and lida = true", Integer.class, a1));
        assertEquals(2, naoLidas(bela, a1));
        assertEquals(1, naoLidas(ana, a1));
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("Ler a conversa fica no log com o id do admin e o do agendamento, sem o texto das mensagens nem os nomes")
    void lerAConversaFicaNoLog(CapturedOutput saida) throws Exception {
        // Só o que a aplicação imprime a partir daqui: o cenário pode ter sido montado neste mesmo teste
        int inicio = saida.getAll().length();

        get(AGENDAMENTOS + "/" + a1 + "/mensagens", admin.token());

        String impresso = saida.getAll().substring(inicio);
        String linha = impresso.lines()
                .filter(l -> l.contains("Conversa do agendamento " + a1 + " lida pelo admin " + admin.id()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Sem a linha de log da leitura: " + impresso));
        assertTrue(linha.contains("INFO"), linha);
        for (String privado : List.of(PERGUNTA, RESPOSTA, AGRADECIMENTO, "Ana Souza", "Estúdio Bela", "@example.com")) {
            assertFalse(impresso.contains(privado), "\"" + privado + "\" apareceu no que a aplicação imprimiu");
        }
    }

    // ---------- acesso e parâmetros, com a aplicação inteira ----------

    @Test
    @DisplayName("Sem token: 401 nas quatro consultas")
    void semToken401() throws Exception {
        for (String rota : rotas()) {
            chamar("GET", rota, null, null, 401);
        }
    }

    @Test
    @DisplayName("Cliente e estúdio logados não recebem nada das quatro consultas, mesmo sobre os próprios dados")
    void contaComumNaoRecebeNada() throws Exception {
        for (String rota : rotas()) {
            for (Conta conta : List.of(ana, bela)) {
                HttpResponse<String> resposta = enviar("GET", rota, null, conta.token());

                assertTrue(resposta.statusCode() == 401 || resposta.statusCode() == 403,
                        rota + " -> " + resposta.statusCode());
                for (String dado : List.of("itens", "servicos", "conteudo", "Ana Souza", "Estúdio Bela", PERGUNTA)) {
                    assertFalse(resposta.body().contains(dado), rota + " -> " + resposta.body());
                }
            }
        }
    }

    // Com o servidor de verdade, o 403 do SecurityConfig passa pelo despacho de erro do Tomcat (/error),
    // que o MockMvc dos testes de fatia web não tem
    @Test
    @DisplayName("Cliente e estúdio logados: a recusa é 403 (logado, mas sem permissão), e não 401")
    void contaComum403() throws Exception {
        for (String rota : rotas()) {
            chamar("GET", rota, null, ana.token(), 403);
            chamar("GET", rota, null, bela.token(), 403);
        }
    }

    @Test
    @DisplayName("Os services recusam quem não é admin mesmo chamados fora das rotas (@PreAuthorize)")
    void servicesSoParaAdmin() {
        UUID agendamento = UUID.fromString(a1);
        UUID estudio = UUID.fromString(bela.id());
        assertThrows(AuthenticationCredentialsNotFoundException.class,
                () -> agendamentoService.listar(null, null, null, null, 0, 20));
        try {
            SecurityContextHolder.getContext().setAuthentication(
                    new TestingAuthenticationToken("conta-comum", "senha", "ROLE_USER", "ROLE_EMPRESA"));
            assertThrows(AccessDeniedException.class, () -> agendamentoService.listar(null, null, null, null, 0, 20));
            assertThrows(AccessDeniedException.class, () -> agendamentoService.listarMensagens(agendamento, estudio));
            assertThrows(AccessDeniedException.class,
                    () -> avaliacaoService.listar(null, null, null, null, null, 0, 20));
            assertThrows(AccessDeniedException.class, () -> estudioService.buscar(estudio));

            SecurityContextHolder.getContext().setAuthentication(
                    new TestingAuthenticationToken("admin", "senha", "ROLE_ADMIN"));
            assertEquals(8, agendamentoService.listar(null, null, null, null, 0, 20).totalItens());
            assertEquals(5, avaliacaoService.listar(null, null, null, null, null, 0, 20).totalItens());
            assertEquals("Estúdio Bela", estudioService.buscar(estudio).nome());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @DisplayName("Página negativa, tamanho fora de 1 a 100 e nota fora de 1 a 5: 400 de regra de negócio")
    void limitesRecusados() throws Exception {
        for (String consulta : List.of(
                AGENDAMENTOS + "?pagina=-1", AGENDAMENTOS + "?tamanho=0", AGENDAMENTOS + "?tamanho=101",
                AVALIACOES + "?pagina=-1", AVALIACOES + "?tamanho=0", AVALIACOES + "?tamanho=101",
                AVALIACOES + "?nota=0", AVALIACOES + "?nota=6")) {
            JsonNode erro = chamar("GET", consulta, null, admin.token(), 400);

            assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText(), consulta);
            assertFalse(erro.get("mensagem").asText().isBlank(), consulta);
        }
        assertEquals("A nota deve ser de 1 a 5",
                chamar("GET", AVALIACOES + "?nota=6", null, admin.token(), 400).get("mensagem").asText());
        // Nos limites, a consulta responde
        get(AGENDAMENTOS + "?tamanho=1", admin.token());
        get(AGENDAMENTOS + "?tamanho=100", admin.token());
    }

    @Test
    @DisplayName("Fim antes do início: 400 com a mesma mensagem do painel da empresa, nas duas listas")
    void periodoInvertido() throws Exception {
        for (String lista : List.of(AGENDAMENTOS, AVALIACOES)) {
            JsonNode erro = chamar("GET", lista + "?dataInicio=2026-03-11&dataFim=2026-03-10", null, admin.token(), 400);

            assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText());
            assertEquals(PERIODO_INVERTIDO, erro.get("mensagem").asText());
            assertEquals(lista, erro.get("path").asText());
        }
    }

    @Test
    @DisplayName("Valor que não existe ou mal formatado (status, tipo, data, id): 400 de requisição inválida")
    void parametrosMalFormatados() throws Exception {
        for (String consulta : List.of(
                AGENDAMENTOS + "?status=ATRASADO", AGENDAMENTOS + "?dataInicio=10/03/2026",
                AGENDAMENTOS + "?usuarioId=nao-e-uuid", AGENDAMENTOS + "/nao-e-uuid/mensagens",
                AVALIACOES + "?tipoAvaliador=ADMIN", AVALIACOES + "?dataFim=2026-02-30", AVALIACOES + "?nota=cinco",
                AVALIACOES + "?usuarioId=123", ESTUDIOS + "nao-e-uuid")) {
            JsonNode erro = chamar("GET", consulta, null, admin.token(), 400);

            assertEquals("REQUISICAO_INVALIDA", erro.get("erro").asText(), consulta);
            assertEquals(400, erro.get("status").asInt());
            assertTrue(erro.has("timestamp"), consulta);
        }
    }

    @Test
    @DisplayName("Datas no limite do calendário: até 31/12/9999 o banco responde; depois disso, 400 e não erro interno")
    void datasNoLimiteDoCalendario() throws Exception {
        assertItens(get(AGENDAMENTOS + "?dataInicio=0001-01-01&dataFim=9999-12-31", admin.token()),
                a1, a2, a3, a4, a5, a6, a7, a8);
        assertItens(get(AVALIACOES + "?dataInicio=0001-01-01&dataFim=9999-12-31", admin.token()), v1, v2, v3, v4, v5);

        // %2B é o "+" que o formato ISO exige nos anos com mais de quatro dígitos
        for (String lista : List.of(AGENDAMENTOS, AVALIACOES)) {
            JsonNode erro = chamar("GET", lista + "?dataFim=%2B10000-01-01", null, admin.token(), 400);

            assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText());
        }
    }

    private static List<String> rotas() {
        return List.of(AGENDAMENTOS, AVALIACOES, ESTUDIOS + bela.id(), AGENDAMENTOS + "/" + a1 + "/mensagens");
    }

    // ---------- leitura das respostas ----------

    private static List<String> ids(JsonNode pagina) {
        return textos(pagina.get("itens"), "id");
    }

    private static List<String> textos(JsonNode lista, String campo) {
        List<String> valores = new ArrayList<>();
        lista.forEach(item -> valores.add(item.get(campo).asText()));
        return valores;
    }

    private static Set<String> campos(JsonNode objeto) {
        Set<String> nomes = new HashSet<>();
        objeto.fieldNames().forEachRemaining(nomes::add);
        return nomes;
    }

    private static JsonNode item(JsonNode pagina, String id) {
        for (JsonNode item : pagina.get("itens")) {
            if (id.equals(item.get("id").asText())) {
                return item;
            }
        }
        throw new AssertionError("Item " + id + " não veio em " + pagina);
    }

    /** Os itens da página, sem depender da ordem, sem repetição e com o total batendo. */
    private static void assertItens(JsonNode pagina, String... esperados) {
        List<String> ids = ids(pagina);
        assertEquals(Set.of(esperados), Set.copyOf(ids), "itens");
        assertEquals(esperados.length, ids.size(), "item repetido");
        assertEquals(esperados.length, pagina.get("totalItens").asInt(), "totalItens");
    }

    /** O Postgres ordena uuid pelos bytes, que é a mesma ordem do texto do id. */
    private static List<String> emOrdemDeId(String um, String outro) {
        return um.compareTo(outro) < 0 ? List.of(um, outro) : List.of(outro, um);
    }

    private static void assertSemDadosSensiveis(String corpo, String... outros) {
        String minusculo = corpo.toLowerCase(Locale.ROOT);
        for (String dado : DADOS_PESSOAIS) {
            assertFalse(corpo.contains(dado), "\"" + dado + "\" apareceu em " + corpo);
        }
        for (String campo : List.of("email", "telefone", "cpf", "cnpj", "documento", "comissao", "senha")) {
            assertFalse(minusculo.contains(campo), "\"" + campo + "\" apareceu em " + corpo);
        }
        for (String outro : outros) {
            assertFalse(minusculo.contains(outro.toLowerCase(Locale.ROOT)), "\"" + outro + "\" apareceu em " + corpo);
        }
    }

    private long naoLidas(Conta conta, String agendamento) throws Exception {
        for (JsonNode conversa : get("/api/mensagens/conversas", conta.token())) {
            if (agendamento.equals(conversa.get("agendamentoId").asText())) {
                return conversa.get("naoLidas").asLong();
            }
        }
        throw new AssertionError("Conversa do agendamento " + agendamento + " não está na lista da conta");
    }

    // ---------- montagem do cenário ----------

    /** A criação automática do admin na subida é de outra parte do trabalho: aqui a conta vai direto ao banco. */
    private Conta criarAdmin() throws Exception {
        Admin novo = new Admin();
        novo.setNome("Admin do teste");
        novo.setEmail("admin@example.com");
        novo.setSenhaHash(passwordEncoder.encode(SENHA));
        novo.setAtivo(true);
        usuarioRepository.save(novo);
        return entrar("admin");
    }

    private Conta novaCliente(String nome, String apelido, String cpf) throws Exception {
        chamar("POST", "/api/auth/registro/cliente", Map.of(
                "nome", nome, "email", apelido + "@example.com", "senha", SENHA, "telefone", "62999990000",
                "cpf", cpf, "dataNascimento", "1995-01-01", "genero", "FEMININO", "endereco", endereco()), null, 201);
        return entrar(apelido);
    }

    private Conta novoEstudio(String nome, String apelido, String cnpj) throws Exception {
        chamar("POST", "/api/auth/registro/empresa", Map.ofEntries(
                Map.entry("nome", nome), Map.entry("email", apelido + "@example.com"), Map.entry("senha", SENHA),
                Map.entry("telefone", "62999990001"), Map.entry("cnpj", cnpj), Map.entry("dataNascimento", "1990-01-01"),
                Map.entry("descricao", "Cortes e escovas"), Map.entry("endereco", endereco()),
                Map.entry("tipoEstabelecimento", "ESTABELECIMENTO"),
                Map.entry("especialidades", List.of("Cabelo", "Unhas")),
                Map.entry("servicos", List.of(Map.of("nome", "Corte", "preco", "80", "duracao", "60")))), null, 201);
        return entrar(apelido);
    }

    private Conta novaAutonoma(String nome, String apelido, String cpf) throws Exception {
        chamar("POST", "/api/auth/registro/empresa", Map.of(
                "nome", nome, "email", apelido + "@example.com", "senha", SENHA, "telefone", "62999990001",
                "cpf", cpf, "dataNascimento", "1990-01-01", "tipoEstabelecimento", "AUTONOMA"), null, 201);
        return entrar(apelido);
    }

    private Conta entrar(String apelido) throws Exception {
        JsonNode login = chamar("POST", "/api/auth/login",
                Map.of("email", apelido + "@example.com", "senha", SENHA), null, 200);
        return new Conta(login.get("id").asText(), login.get("token").asText());
    }

    private Map<String, Object> endereco() {
        return Map.of("cep", "74000000", "logradouro", "Rua A", "numero", "1",
                "bairro", "Centro", "cidade", "Goiania", "estado", "GO");
    }

    private String primeiroServico(Conta estudio) throws Exception {
        return get("/api/empresas/" + estudio.id() + "/servicos", estudio.token()).get(0).get("id").asText();
    }

    private String novoServico(Conta estudio, String nome, int minutos, int preco) throws Exception {
        return chamar("POST", "/api/empresas/" + estudio.id() + "/servicos",
                Map.of("nome", nome, "duracaoMinutos", minutos, "preco", preco), estudio.token(), 201).get("id").asText();
    }

    private String novaFuncionaria(Conta estudio, String nome) throws Exception {
        return chamar("POST", "/api/empresas/" + estudio.id() + "/funcionarias",
                Map.of("nome", nome, "comissaoPercentual", 35), estudio.token(), 201).get("id").asText();
    }

    /** Abre todos os dias das 8h às 20h, menos o domingo, que tem o horário informado. Enviado com o domingo no fim. */
    private void abrir(Conta estudio, String domingoAbre, String domingoFecha) throws Exception {
        List<Map<String, String>> semana = new ArrayList<>();
        for (String dia : List.of("SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO")) {
            semana.add(Map.of("diaSemana", dia, "horaInicio", "08:00", "horaFim", "20:00"));
        }
        semana.add(Map.of("diaSemana", "DOMINGO", "horaInicio", domingoAbre, "horaFim", domingoFecha));
        chamar("PUT", "/api/empresas/" + estudio.id() + "/disponibilidade", Map.of("dias", semana), estudio.token(), 200);
    }

    /** A API só aceita horário futuro dentro do expediente: todo agendamento nasce daqui a 3 dias, às 10h. */
    private String agendar(Conta cliente, Conta estudio, String servico, String funcionaria, String formaPagamento,
                           String observacoes) throws Exception {
        Map<String, Object> corpo = new HashMap<>(Map.of("empresaId", estudio.id(), "servicoId", servico,
                "dataHoraInicio", hoje.plusDays(3) + "T10:00:00"));
        if (funcionaria != null) {
            corpo.put("funcionariaId", funcionaria);
        }
        if (formaPagamento != null) {
            corpo.put("formaPagamento", formaPagamento);
        }
        if (observacoes != null) {
            corpo.put("observacoes", observacoes);
        }
        return chamar("POST", "/api/agendamentos/cliente/" + cliente.id(), corpo, cliente.token(), 201)
                .get("id").asText();
    }

    /** Leva o atendimento para a data do cenário direto no banco, e com isso libera o horário em que ele nasceu. */
    private void mover(String agendamento, LocalDateTime inicio) {
        jdbc.update("update agendamento set data_hora_inicio = ?, data_hora_fim = ? where id = ?::uuid",
                inicio, inicio.plusMinutes(60), agendamento);
    }

    private String avaliar(String lado, Conta quem, String agendamento, int nota, String comentario) throws Exception {
        Map<String, Object> corpo = new HashMap<>(Map.of("agendamentoId", agendamento, "nota", nota));
        if (comentario != null) {
            corpo.put("comentario", comentario);
        }
        return chamar("POST", "/api/avaliacoes/" + lado, corpo, quem.token(), 201).get("id").asText();
    }

    private void criadaEm(String avaliacao, LocalDateTime quando) {
        jdbc.update("update avaliacao set data_criacao = ? where id = ?::uuid", quando, avaliacao);
    }

    private String enviarMensagem(Conta quem, String agendamento, String texto) throws Exception {
        return chamar("POST", "/api/mensagens/remetente/" + quem.id(),
                Map.of("agendamentoId", agendamento, "conteudo", texto), quem.token(), 201).get("id").asText();
    }

    private void enviadaEm(String mensagem, LocalDateTime quando) {
        jdbc.update("update mensagem set data_envio = ? where id = ?::uuid", quando, mensagem);
    }

    private void enviarFoto(Conta estudio) throws IOException, InterruptedException {
        String limite = "limite-do-teste";
        ByteArrayOutputStream corpo = new ByteArrayOutputStream();
        corpo.write(("--" + limite + "\r\nContent-Disposition: form-data; name=\"arquivo\"; filename=\"foto.png\""
                + "\r\nContent-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        corpo.write(PNG);
        corpo.write(("\r\n--" + limite + "--\r\n").getBytes(StandardCharsets.UTF_8));
        HttpRequest pedido = HttpRequest.newBuilder(
                        URI.create("http://localhost:" + porta + "/api/empresas/" + estudio.id() + "/portfolio"))
                .header("Content-Type", "multipart/form-data; boundary=" + limite)
                .header("Authorization", "Bearer " + estudio.token())
                .POST(HttpRequest.BodyPublishers.ofByteArray(corpo.toByteArray()))
                .build();
        HttpResponse<String> resposta = http.send(pedido, HttpResponse.BodyHandlers.ofString());
        assertEquals(201, resposta.statusCode(), resposta.body());
    }

    // ---------- HTTP ----------

    private HttpResponse<String> enviar(String metodo, String caminho, Object corpo, String token)
            throws IOException, InterruptedException {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .header("Content-Type", "application/json")
                .method(metodo, corpo == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corpo)));
        if (token != null) {
            pedido.header("Authorization", "Bearer " + token);
        }
        return http.send(pedido.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode chamar(String metodo, String caminho, Object corpo, String token, int esperado)
            throws IOException, InterruptedException {
        HttpResponse<String> resposta = enviar(metodo, caminho, corpo, token);
        assertEquals(esperado, resposta.statusCode(), metodo + " " + caminho + " -> " + resposta.body());
        return resposta.body().isBlank() ? json.nullNode() : json.readTree(resposta.body());
    }

    private JsonNode get(String caminho, String token) throws IOException, InterruptedException {
        return chamar("GET", caminho, null, token, 200);
    }

    /** O corpo como veio, para procurar o que não pode estar nele. Sempre com o token do admin. */
    private String cru(String caminho) throws IOException, InterruptedException {
        HttpResponse<String> resposta = enviar("GET", caminho, null, admin.token());
        assertEquals(200, resposta.statusCode(), caminho + " -> " + resposta.body());
        return resposta.body();
    }
}
