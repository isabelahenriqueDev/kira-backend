package br.com.kira.kirabackend.integracao;

import br.com.kira.kirabackend.domain.entity.Admin;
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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Lista e detalhe das contas do admin pela API, com o Postgres de verdade: filtros, busca, paginação,
 * situação da conta, documento mascarado e o que não pode sair na resposta (LGPD). As 16 contas são criadas
 * uma vez, pelas rotas reais, e nenhum teste as altera.
 *
 * <pre>
 * admin     Admin Kira
 * ana       Ana Souza         cliente, CPF só com dígitos, verificada (depois de uma reprovação)
 * joao      João Araújo       cliente, CPF gravado com pontuação, em análise (depois de uma aprovação)
 * erica     Érica Lima        cliente
 * cem       Cem% Garantido    cliente
 * maria     Maria_Clara       cliente
 * bia       Bia Lopes         cliente bloqueada
 * carol     (excluída)        cliente que excluiu a conta; tinha uma verificação aprovada
 * bela      Estúdio Bela      estabelecimento com CNPJ, verificação reprovada
 * iris      Manicure Íris     autônoma só com CPF, verificação pendente
 * pontuado  Espaço Pontuado   estabelecimento com o CNPJ gravado com pontuação
 * fechado   (excluído)        estúdio que excluiu a conta
 * dani, fe, gil               clientes bloqueadas com e-mail parecido com o da conta excluída
 * hebe                        cliente ativa com o e-mail no formato da conta excluída
 * Agendamentos no bela: ana tem 2 concluídos (avaliou os dois, o bela avaliou um) e 1 pendente; joao, 1 cancelado
 * </pre>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class AdminUsuariosComBancoRealTest {

    private static final String USUARIOS = "/api/admin/usuarios";
    private static final String SENHA = "Senha1234";
    private static final int TOTAL_DE_CONTAS = 16;
    private static final Set<String> CAMPOS_DA_PAGINA = Set.of("itens", "pagina", "tamanho", "totalItens", "totalPaginas");
    private static final Set<String> CAMPOS_DO_ITEM =
            Set.of("id", "nome", "email", "tipo", "ativo", "situacao", "verificacao", "dataCriacao");
    private static final Set<String> CAMPOS_DO_DETALHE = Set.of("id", "nome", "email", "telefone", "tipo",
            "tipoEstabelecimento", "ativo", "situacao", "documento", "cidade", "estado", "verificacao", "dataCriacao",
            "totais");
    private static final Pattern HASH_BCRYPT = Pattern.compile("\\$2[aby]\\$\\d{2}\\$");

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

    /** As contas pelo apelido usado nos testes, na ordem em que foram criadas. */
    private static final Map<String, Conta> CONTAS = new LinkedHashMap<>();
    private static String tokenDoAdmin;

    @BeforeEach
    void preparar() throws Exception {
        if (tokenDoAdmin != null) {
            return;
        }
        novaCliente("ana", "Ana Souza", "ana.souza@example.com", "52998224725");
        // Os e-mails de joao, erica e iris não repetem o nome: a busca pelo nome só encontra pelo nome
        novaCliente("joao", "João Araújo", "jo@example.com", "111.444.777-35");
        novaCliente("erica", "Érica Lima", "e.lima@example.com", "74115060107");
        novaCliente("cem", "Cem% Garantido", "cem@example.com", "39053344705");
        novaCliente("maria", "Maria_Clara", "maria@example.com", "12345678909");
        novaCliente("bia", "Bia Lopes", "bia@example.com", "86288366757");
        novaCliente("carol", "Carol Dias", "carol@example.com", "98765432100");
        novoEstudio("bela", "Estúdio Bela", "bela@example.com", "cnpj", "11444777000161", "ESTABELECIMENTO");
        novoEstudio("iris", "Manicure Íris", "unhas@example.com", "cpf", "71428793860", "AUTONOMA");
        novoEstudio("pontuado", "Espaço Pontuado", "pontuado@example.com", "cnpj", "11.222.333/0001-81",
                "ESTABELECIMENTO");
        novoEstudio("fechado", "Studio Fechado", "fechado@example.com", "cnpj", "12345678000195", "ESTABELECIMENTO");
        novaCliente("dani", "Dani Reis", "dani@example.com", "20481593705");
        novaCliente("fe", "Fê Nunes", "fe@example.com", "31642705853");
        novaCliente("gil", "Gil Prado", "gil@example.com", "42753816964");
        novaCliente("hebe", "Hebe Rocha", "hebe@example.com", "53864927056");

        String servico = esperar(200, "GET", "/api/empresas/" + id("bela") + "/servicos", null, token("bela"))
                .get(0).get("id").asText();
        String avaliadoPelosDois = concluido("ana", servico, 8);
        avaliar("cliente", avaliadoPelosDois, "ana");
        avaliar("empresa", avaliadoPelosDois, "bela");
        avaliar("cliente", concluido("ana", servico, 9), "ana");
        agendar("ana", servico, 10);
        esperar(200, "PATCH", "/api/agendamentos/" + agendar("joao", servico, 11) + "/cancelar", null, token("joao"));

        verificacao("ana", "CLIENTE", "REJECTED", 2);
        verificacao("ana", "CLIENTE", "VERIFIED", 1);
        verificacao("joao", "CLIENTE", "VERIFIED", 2);
        verificacao("joao", "CLIENTE", "IN_REVIEW", 1);
        verificacao("bela", "EMPRESA", "REJECTED", 1);
        verificacao("iris", "EMPRESA", "PENDING", 1);
        verificacao("carol", "CLIENTE", "VERIFIED", 1);

        esperar(204, "DELETE", "/api/perfil", Map.of("senha", SENHA), token("carol"));
        esperar(204, "DELETE", "/api/perfil", Map.of("senha", SENHA), token("fechado"));
        jdbc.update("update usuario set ativo = false where id = ?::uuid", id("bia"));

        // Nenhuma destas foi excluída pela regra de Usuario.foiExcluida(): tem "@", muda a caixa ou não começa igual
        String prefixo = Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA;
        comEmail("dani", prefixo + "dani@example.com", false);
        comEmail("fe", prefixo.toUpperCase(Locale.ROOT) + "fe", false);
        comEmail("gil", "gil-" + prefixo + "1", false);
        // Esta está no formato da conta excluída, mas com ativo = true: a regra olha só o e-mail
        comEmail("hebe", prefixo + "hebe", true);
        // Criadas no mesmo instante: a ordem entre elas depende só do id
        jdbc.update("update usuario set data_criacao = '2026-01-15 10:00:00' where id in (?::uuid, ?::uuid, ?::uuid, ?::uuid)",
                id("dani"), id("fe"), id("gil"), id("hebe"));

        Admin admin = new Admin();
        admin.setNome("Admin Kira");
        admin.setEmail("admin@example.com");
        admin.setSenhaHash(passwordEncoder.encode(SENHA));
        usuarioRepository.save(admin);
        Conta conta = entrar("admin@example.com");
        CONTAS.put("admin", conta);
        tokenDoAdmin = conta.token();
    }

    // ---------- lista: ordem e conteúdo ----------

    @Test
    @DisplayName("Sem filtros: todas as contas, a mais nova primeiro e o id desempatando as criadas no mesmo instante")
    void semFiltros() throws Exception {
        JsonNode pagina = lista("?tamanho=100");

        assertEquals(ordemEsperada(), ids(pagina));
        assertEquals(TOTAL_DE_CONTAS, pagina.get("totalItens").asInt());
        assertEquals(1, pagina.get("totalPaginas").asInt());
        assertEquals(id("admin"), pagina.get("itens").get(0).get("id").asText());
    }

    @Test
    @DisplayName("Sem parâmetros: página 0 com 20 contas por página")
    void padroesDaPagina() throws Exception {
        JsonNode pagina = lista("");

        assertEquals(0, pagina.get("pagina").asInt());
        assertEquals(20, pagina.get("tamanho").asInt());
        assertEquals(TOTAL_DE_CONTAS, pagina.get("itens").size());
    }

    @Test
    @DisplayName("Item da lista: os dados da conta, o tipo vindo da tabela filha e a data de criação gravada")
    void itemDaLista() throws Exception {
        ObjectNode esperado = json.createObjectNode();
        esperado.put("id", id("ana"));
        esperado.put("nome", "Ana Souza");
        esperado.put("email", "ana.souza@example.com");
        esperado.put("tipo", "CLIENTE");
        esperado.put("ativo", true);
        esperado.put("situacao", "ATIVA");
        esperado.put("verificacao", "VERIFIED");
        esperado.put("dataCriacao", criadaEm("ana"));

        assertEquals(esperado, item("ana"));
        assertEquals("EMPRESA", item("bela").get("tipo").asText());
        assertEquals("ADMIN", item("admin").get("tipo").asText());
    }

    // ---------- lista: filtros ----------

    @Test
    @DisplayName("Filtro por tipo: cada tipo traz só as suas contas, e os três juntos dão todas")
    void filtroPorTipo() throws Exception {
        assertEquals(contas("ana", "joao", "erica", "cem", "maria", "bia", "carol", "dani", "fe", "gil", "hebe"),
                encontradas("?tipo=CLIENTE"));
        assertEquals(contas("bela", "iris", "pontuado", "fechado"), encontradas("?tipo=EMPRESA"));
        assertEquals(contas("admin"), encontradas("?tipo=ADMIN"));
    }

    @Test
    @DisplayName("Filtro ativo=true: só as contas ativas")
    void filtroAtivas() throws Exception {
        assertEquals(contas("admin", "ana", "joao", "erica", "cem", "maria", "bela", "iris", "pontuado", "hebe"),
                encontradas("?ativo=true"));
    }

    @Test
    @DisplayName("Filtro ativo=false: traz as bloqueadas e as excluídas")
    void filtroInativas() throws Exception {
        assertEquals(contas("bia", "dani", "fe", "gil", "carol", "fechado"), encontradas("?ativo=false"));
    }

    @Test
    @DisplayName("Filtro por verificação: vale o status da tentativa mais recente, e não o de uma anterior")
    void filtroPorVerificacao() throws Exception {
        // ana foi reprovada e depois aprovada; joao foi aprovado e depois caiu em análise
        assertEquals(contas("ana"), encontradas("?verificacao=VERIFIED"));
        assertEquals(contas("joao"), encontradas("?verificacao=IN_REVIEW"));
        assertEquals(contas("bela"), encontradas("?verificacao=REJECTED"));
        assertEquals(contas("iris"), encontradas("?verificacao=PENDING"));
    }

    @Test
    @DisplayName("Filtro SEM_VERIFICACAO: quem nunca enviou, incluindo a conta excluída, que perdeu a verificação")
    void filtroSemVerificacao() throws Exception {
        assertEquals(contas("admin", "erica", "cem", "maria", "bia", "carol", "pontuado", "fechado", "dani", "fe",
                "gil", "hebe"), encontradas("?verificacao=SEM_VERIFICACAO"));
    }

    @Test
    @DisplayName("Filtros combinados: a conta precisa passar em todos")
    void filtrosCombinados() throws Exception {
        assertEquals(contas("bia", "carol", "dani", "fe", "gil"), encontradas("?tipo=CLIENTE&ativo=false"));
        assertEquals(contas("fechado"), encontradas("?tipo=EMPRESA&ativo=false"));
        assertEquals(contas("bela"), encontradas("?tipo=EMPRESA&verificacao=REJECTED"));
        assertEquals(contas("ana"), encontradas("?tipo=CLIENTE&ativo=true&verificacao=VERIFIED&busca=souza"));
        assertEquals(contas("carol", "fechado", "dani", "fe", "gil"),
                encontradas("?ativo=false&verificacao=SEM_VERIFICACAO&busca=conta-excluida"));
    }

    @Test
    @DisplayName("Filtros combinados que nenhuma conta atende: lista vazia com totais zerados")
    void filtrosSemResultado() throws Exception {
        // A reprovação da ana é antiga, o admin está ativo e nenhum estúdio se chama Souza
        for (String consulta : List.of("?tipo=CLIENTE&verificacao=REJECTED", "?tipo=ADMIN&ativo=false",
                "?tipo=EMPRESA&busca=souza")) {
            JsonNode pagina = lista(consulta);

            assertTrue(pagina.get("itens").isEmpty(), consulta);
            assertEquals(0, pagina.get("totalItens").asInt(), consulta);
            assertEquals(0, pagina.get("totalPaginas").asInt(), consulta);
        }
    }

    // ---------- lista: busca ----------

    @Test
    @DisplayName("Busca por trecho do nome, sem diferenciar maiúscula nem acento, na busca e no nome gravado")
    void buscaPorNome() throws Exception {
        for (String busca : List.of("joao", "João", "JOÃO", "araujo", "ARAÚJO", "o ara")) {
            assertEquals(contas("joao"), encontradas("?busca=" + q(busca)), busca);
        }
        assertEquals(contas("ana"), encontradas("?busca=" + q("sóuza")));
    }

    @Test
    @DisplayName("Busca por nome que começa com letra maiúscula acentuada")
    void buscaPorNomeComInicialAcentuada() throws Exception {
        assertEquals(contas("erica"), encontradas("?busca=erica"));
        assertEquals(contas("iris"), encontradas("?busca=iris"));
    }

    @Test
    @DisplayName("Busca por trecho do e-mail, sem diferenciar maiúscula")
    void buscaPorEmail() throws Exception {
        assertEquals(contas("ana"), encontradas("?busca=" + q("ana.souza@")));
        assertEquals(contas("ana"), encontradas("?busca=" + q("ANA.SOUZA@EXAMPLE.COM")));
        assertEquals(contas("iris"), encontradas("?busca=" + q("unhas@")));
    }

    @Test
    @DisplayName("Busca com % e _: valem como texto, e não como curingas do LIKE")
    void buscaComCuringas() throws Exception {
        assertEquals(contas("cem"), encontradas("?busca=" + q("%")));
        assertEquals(contas("maria"), encontradas("?busca=" + q("_")));
        assertEquals(contas("cem"), encontradas("?busca=" + q("m% g")));
        assertEquals(contas("maria"), encontradas("?busca=" + q("a_c")));
    }

    @Test
    @DisplayName("Busca com barra invertida: não quebra a consulta e não encontra ninguém")
    void buscaComBarraInvertida() throws Exception {
        assertEquals(Set.of(), encontradas("?busca=" + q("\\")));
    }

    @Test
    @DisplayName("Busca vazia ou só com espaços: não filtra nada")
    void buscaEmBranco() throws Exception {
        assertEquals(TOTAL_DE_CONTAS, lista("?busca=").get("totalItens").asInt());
        assertEquals(TOTAL_DE_CONTAS, lista("?busca=" + q("   ")).get("totalItens").asInt());
    }

    @Test
    @DisplayName("Busca que ninguém atende: lista vazia")
    void buscaSemResultado() throws Exception {
        assertEquals(Set.of(), encontradas("?busca=" + q("ninguém com este nome")));
    }

    // ---------- lista: paginação ----------

    @Test
    @DisplayName("Paginação: as páginas juntas dão todas as contas, na ordem, sem repetir nem pular nenhuma")
    void paginasNaoRepetemNemPulam() throws Exception {
        List<String> vistas = new ArrayList<>();
        for (int numero = 0; numero < 4; numero++) {
            JsonNode pagina = lista("?tamanho=5&pagina=" + numero);
            vistas.addAll(ids(pagina));

            assertEquals(numero, pagina.get("pagina").asInt());
            assertEquals(5, pagina.get("tamanho").asInt());
            assertEquals(TOTAL_DE_CONTAS, pagina.get("totalItens").asInt());
            assertEquals(4, pagina.get("totalPaginas").asInt());
            assertEquals(numero < 3 ? 5 : 1, pagina.get("itens").size());
        }

        assertEquals(ordemEsperada(), vistas);
    }

    @Test
    @DisplayName("Paginação com filtro: os totais contam só as contas do filtro")
    void paginacaoComFiltro() throws Exception {
        List<String> vistas = new ArrayList<>();
        for (int numero = 0; numero < 3; numero++) {
            JsonNode pagina = lista("?tipo=CLIENTE&tamanho=4&pagina=" + numero);
            vistas.addAll(ids(pagina));

            assertEquals(11, pagina.get("totalItens").asInt());
            assertEquals(3, pagina.get("totalPaginas").asInt());
        }

        assertEquals(11, vistas.size());
        assertEquals(encontradas("?tipo=CLIENTE"), new HashSet<>(vistas));
    }

    @Test
    @DisplayName("Página depois da última: vem vazia, com os totais de sempre")
    void paginaAlemDoFim() throws Exception {
        JsonNode pagina = lista("?tamanho=5&pagina=4");

        assertTrue(pagina.get("itens").isEmpty());
        assertEquals(4, pagina.get("pagina").asInt());
        assertEquals(TOTAL_DE_CONTAS, pagina.get("totalItens").asInt());
        assertEquals(4, pagina.get("totalPaginas").asInt());
    }

    @Test
    @DisplayName("Tamanho 100 é aceito; 0, 101 e página negativa respondem 400 de regra de negócio")
    void limitesDaPaginacao() throws Exception {
        esperar(200, "GET", USUARIOS + "?tamanho=100", null, tokenDoAdmin);
        for (String consulta : List.of("?tamanho=0", "?tamanho=101")) {
            JsonNode erro = esperar(400, "GET", USUARIOS + consulta, null, tokenDoAdmin);
            assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText());
            assertEquals("O tamanho da página deve ser de 1 a 100", erro.get("mensagem").asText());
        }
        JsonNode erro = esperar(400, "GET", USUARIOS + "?pagina=-1", null, tokenDoAdmin);
        assertEquals("A página não pode ser negativa", erro.get("mensagem").asText());
    }

    // ---------- situação da conta ----------

    @Test
    @DisplayName("Conta excluída pela rota de exclusão: situação EXCLUIDA, anonimizada e sem verificação, na lista e no detalhe")
    void contaExcluida() throws Exception {
        for (String apelido : List.of("carol", "fechado")) {
            for (JsonNode conta : List.of(item(apelido), detalhe(apelido))) {
                assertEquals("EXCLUIDA", conta.get("situacao").asText(), apelido);
                assertFalse(conta.get("ativo").asBoolean(), apelido);
                assertEquals("Conta excluída", conta.get("nome").asText(), apelido);
                assertEquals(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + id(apelido), conta.get("email").asText(), apelido);
                assertTrue(conta.get("verificacao").isNull(), apelido);
            }
        }
        assertEquals("CLIENTE", detalhe("carol").get("tipo").asText());
        assertEquals("EMPRESA", detalhe("fechado").get("tipo").asText());
    }

    @Test
    @DisplayName("Detalhe de conta excluída: sem documento, telefone, cidade nem estado")
    void detalheDeContaExcluida() throws Exception {
        // A coluna do CPF da cliente excluída não fica vazia: recebe um valor que não é de ninguém
        assertNotNull(jdbc.queryForObject("select cpf from cliente where id = ?::uuid", String.class, id("carol")));

        for (String apelido : List.of("carol", "fechado")) {
            JsonNode conta = detalhe(apelido);
            for (String campo : List.of("documento", "telefone", "cidade", "estado")) {
                assertTrue(conta.get(campo).isNull(), apelido + " " + campo);
            }
        }
    }

    @Test
    @DisplayName("Conta bloqueada (ativo = false no banco): situação BLOQUEADA, com os dados dela mantidos")
    void contaBloqueada() throws Exception {
        for (JsonNode conta : List.of(item("bia"), detalhe("bia"))) {
            assertEquals("BLOQUEADA", conta.get("situacao").asText());
            assertFalse(conta.get("ativo").asBoolean());
            assertEquals("Bia Lopes", conta.get("nome").asText());
            assertEquals("bia@example.com", conta.get("email").asText());
        }
        assertEquals("***.883.667-**", detalhe("bia").get("documento").asText());
        assertEquals("62999990000", detalhe("bia").get("telefone").asText());
    }

    @Test
    @DisplayName("A regra de conta excluída do SQL da lista dá o mesmo resultado que Usuario.foiExcluida(), conta por conta")
    void mesmaRegraDoMetodo() throws Exception {
        Map<String, String> situacaoNaLista = new HashMap<>();
        lista("?tamanho=100").get("itens")
                .forEach(conta -> situacaoNaLista.put(conta.get("id").asText(), conta.get("situacao").asText()));
        List<Usuario> contas = usuarioRepository.findAll();

        assertEquals(TOTAL_DE_CONTAS, contas.size());
        for (Usuario conta : contas) {
            boolean excluidaNaLista = "EXCLUIDA".equals(situacaoNaLista.get(conta.getId().toString()));
            assertEquals(conta.foiExcluida(), excluidaNaLista, conta.getEmail());
        }
        // E-mail parecido com o da conta excluída não basta: tem "@", muda a caixa ou não começa com o prefixo
        for (String apelido : List.of("dani", "fe", "gil")) {
            assertEquals("BLOQUEADA", situacaoNaLista.get(id(apelido)), apelido);
        }
        // O formato exato vale mesmo com ativo = true, como no método
        assertEquals("EXCLUIDA", situacaoNaLista.get(id("hebe")));
        assertTrue(item("hebe").get("ativo").asBoolean());
    }

    @Test
    @DisplayName("Lista e detalhe dizem a mesma coisa de cada conta")
    void listaEDetalheConcordam() throws Exception {
        for (JsonNode daLista : lista("?tamanho=100").get("itens")) {
            JsonNode doDetalhe = esperar(200, "GET", USUARIOS + "/" + daLista.get("id").asText(), null, tokenDoAdmin);

            for (String campo : CAMPOS_DO_ITEM) {
                assertEquals(daLista.get(campo), doDetalhe.get(campo), campo + " de " + daLista.get("email").asText());
            }
        }
    }

    // ---------- detalhe ----------

    @Test
    @DisplayName("Detalhe de cliente: dados da conta, CPF mascarado, cidade e estado, verificação e totais")
    void detalheDeCliente() throws Exception {
        ObjectNode esperado = json.createObjectNode();
        esperado.put("id", id("ana"));
        esperado.put("nome", "Ana Souza");
        esperado.put("email", "ana.souza@example.com");
        esperado.put("telefone", "62999990000");
        esperado.put("tipo", "CLIENTE");
        esperado.putNull("tipoEstabelecimento");
        esperado.put("ativo", true);
        esperado.put("situacao", "ATIVA");
        esperado.put("documento", "***.982.247-**");
        esperado.put("cidade", "Goiânia");
        esperado.put("estado", "GO");
        esperado.put("verificacao", "VERIFIED");
        esperado.put("dataCriacao", criadaEm("ana"));
        esperado.putObject("totais").put("agendamentos", 3).put("avaliacoesFeitas", 2).put("avaliacoesRecebidas", 1);

        assertEquals(esperado, detalhe("ana"));
    }

    @Test
    @DisplayName("Detalhe de estúdio com CNPJ: tipo de estabelecimento, CNPJ mascarado e totais vistos pelo lado do estúdio")
    void detalheDeEstudioComCnpj() throws Exception {
        JsonNode bela = detalhe("bela");

        assertEquals("EMPRESA", bela.get("tipo").asText());
        assertEquals("ESTABELECIMENTO", bela.get("tipoEstabelecimento").asText());
        assertEquals("**.444.777/0001-**", bela.get("documento").asText());
        assertEquals("Goiânia", bela.get("cidade").asText());
        assertEquals("GO", bela.get("estado").asText());
        assertEquals("62999990001", bela.get("telefone").asText());
        assertEquals("REJECTED", bela.get("verificacao").asText());
        // As avaliações da ana são as recebidas do estúdio, e a que ele fez é a recebida dela
        assertEquals(totais(4, 1, 2), bela.get("totais"));
    }

    @Test
    @DisplayName("Detalhe de estúdio só com CPF (autônoma): mostra o CPF mascarado")
    void detalheDeEstudioSoComCpf() throws Exception {
        JsonNode iris = detalhe("iris");

        assertEquals("AUTONOMA", iris.get("tipoEstabelecimento").asText());
        assertEquals("***.287.938-**", iris.get("documento").asText());
        assertEquals("PENDING", iris.get("verificacao").asText());
        assertEquals(totais(0, 0, 0), iris.get("totais"));
    }

    @Test
    @DisplayName("Documento gravado com pontuação: a máscara sai igual à do documento só com dígitos")
    void documentoGravadoComPontuacao() throws Exception {
        assertEquals("111.444.777-35",
                jdbc.queryForObject("select cpf from cliente where id = ?::uuid", String.class, id("joao")));
        assertEquals("11.222.333/0001-81",
                jdbc.queryForObject("select cnpj from empresa where id = ?::uuid", String.class, id("pontuado")));

        assertEquals("***.444.777-**", detalhe("joao").get("documento").asText());
        assertEquals("**.222.333/0001-**", detalhe("pontuado").get("documento").asText());
    }

    @Test
    @DisplayName("Detalhe de admin: tipo ADMIN, sem documento, telefone, endereço, tipo de estabelecimento nem totais")
    void detalheDeAdmin() throws Exception {
        JsonNode admin = detalhe("admin");

        assertEquals("ADMIN", admin.get("tipo").asText());
        assertEquals("Admin Kira", admin.get("nome").asText());
        assertEquals("ATIVA", admin.get("situacao").asText());
        for (String campo : List.of("documento", "telefone", "cidade", "estado", "tipoEstabelecimento", "verificacao")) {
            assertTrue(admin.get(campo).isNull(), campo);
        }
        assertEquals(totais(0, 0, 0), admin.get("totais"));
    }

    @Test
    @DisplayName("Totais do detalhe: agendamentos em qualquer status, inclusive o cancelado")
    void totaisContamQualquerStatus() throws Exception {
        assertEquals(totais(1, 0, 0), detalhe("joao").get("totais"));
        assertEquals("CANCELADO", jdbc.queryForObject("select status from agendamento where cliente_id = ?::uuid",
                String.class, id("joao")));
    }

    @Test
    @DisplayName("Detalhe de conta que não existe: 404 com \"Usuário não encontrado\"")
    void detalheInexistente() throws Exception {
        JsonNode erro = esperar(404, "GET", USUARIOS + "/" + UUID.randomUUID(), null, tokenDoAdmin);

        assertEquals("RECURSO_NAO_ENCONTRADO", erro.get("erro").asText());
        assertEquals("Usuário não encontrado", erro.get("mensagem").asText());
    }

    // ---------- LGPD: o que não pode sair ----------

    @Test
    @DisplayName("LGPD: a lista só tem os campos do contrato, sem telefone, documento nem endereço")
    void listaSoComOsCamposDoContrato() throws Exception {
        JsonNode pagina = lista("?tamanho=100");

        assertEquals(CAMPOS_DA_PAGINA, campos(pagina));
        for (JsonNode conta : pagina.get("itens")) {
            assertEquals(CAMPOS_DO_ITEM, campos(conta), conta.get("email").asText());
        }
        String cru = cru(USUARIOS + "?tamanho=100");
        for (String proibido : List.of("62999990000", "62999990001", "***", "Goiânia", "74000000")) {
            assertFalse(cru.contains(proibido), proibido);
        }
    }

    @Test
    @DisplayName("LGPD: o detalhe só tem os campos do contrato, sem nascimento, gênero, rua, CEP nem coordenadas")
    void detalheSoComOsCamposDoContrato() throws Exception {
        for (String apelido : CONTAS.keySet()) {
            JsonNode conta = detalhe(apelido);

            assertEquals(CAMPOS_DO_DETALHE, campos(conta), apelido);
            assertEquals(Set.of("agendamentos", "avaliacoesFeitas", "avaliacoesRecebidas"), campos(conta.get("totais")),
                    apelido);
        }
        String cru = cru(USUARIOS + "/" + id("ana"));
        for (String proibido : List.of("1995-01-01", "FEMININO", "Rua A", "74000000", "Centro")) {
            assertFalse(cru.contains(proibido), proibido);
        }
    }

    @Test
    @DisplayName("LGPD: nenhuma resposta do admin traz senha, hash BCrypt nem documento completo")
    void semSenhaNemDocumentoCompleto() throws Exception {
        List<String> respostas = new ArrayList<>();
        respostas.add(cru(USUARIOS + "?tamanho=100"));
        respostas.add(cru("/api/admin/indicadores"));
        for (String apelido : CONTAS.keySet()) {
            respostas.add(cru(USUARIOS + "/" + id(apelido)));
        }
        List<String> hashes = jdbc.queryForList("select senha_hash from usuario", String.class);
        List<String> documentos = documentosGravados();

        assertEquals(TOTAL_DE_CONTAS, hashes.size());
        // CPF e CNPJ sem pontuação, e os gravados com pontuação nas duas formas
        assertTrue(documentos.containsAll(List.of("52998224725", "11444777000161", "71428793860",
                "111.444.777-35", "11144477735", "11.222.333/0001-81", "11222333000181")));
        for (String resposta : respostas) {
            assertFalse(resposta.toLowerCase(Locale.ROOT).contains("senha"), resposta);
            assertFalse(HASH_BCRYPT.matcher(resposta).find(), resposta);
            hashes.forEach(hash -> assertFalse(resposta.contains(hash), resposta));
            documentos.forEach(documento -> assertFalse(resposta.contains(documento), documento + " em " + resposta));
        }
    }

    // ---------- acesso, com o servidor de verdade ----------

    @Test
    @DisplayName("Sem login: 401 na lista, no detalhe e nos indicadores")
    void semLogin() throws Exception {
        esperar(401, "GET", USUARIOS, null, null);
        esperar(401, "GET", USUARIOS + "/" + id("ana"), null, null);
        esperar(401, "GET", "/api/admin/indicadores", null, null);
    }

    @Test
    @DisplayName("Cliente e estúdio logados: 403 nas rotas do admin, inclusive para ver a própria conta")
    void contaComum() throws Exception {
        // Com o servidor de verdade, e não o MockMvc: a recusa da regra de URL passa pelo encaminhamento de erro do Tomcat
        for (String apelido : List.of("ana", "bela")) {
            esperar(403, "GET", USUARIOS, null, token(apelido));
            esperar(403, "GET", USUARIOS + "/" + id(apelido), null, token(apelido));
            esperar(403, "GET", "/api/admin/indicadores", null, token(apelido));
        }
    }

    // ---------- consultas ----------

    private JsonNode lista(String consulta) throws Exception {
        return esperar(200, "GET", USUARIOS + consulta, null, tokenDoAdmin);
    }

    /** As contas que a consulta traz, sem olhar a ordem. Usa o tamanho máximo para vir tudo numa página. */
    private Set<String> encontradas(String consulta) throws Exception {
        JsonNode pagina = lista(consulta + "&tamanho=100");
        List<String> ids = ids(pagina);
        assertEquals(ids.size(), pagina.get("totalItens").asInt(), consulta);
        assertEquals(ids.size(), new HashSet<>(ids).size(), consulta);
        return new HashSet<>(ids);
    }

    private JsonNode item(String apelido) throws Exception {
        for (JsonNode conta : lista("?tamanho=100").get("itens")) {
            if (id(apelido).equals(conta.get("id").asText())) {
                return conta;
            }
        }
        throw new AssertionError(apelido + " não está na lista");
    }

    private JsonNode detalhe(String apelido) throws Exception {
        return esperar(200, "GET", USUARIOS + "/" + id(apelido), null, tokenDoAdmin);
    }

    private static List<String> ids(JsonNode pagina) {
        List<String> ids = new ArrayList<>();
        pagina.get("itens").forEach(conta -> ids.add(conta.get("id").asText()));
        return ids;
    }

    private static Set<String> campos(JsonNode objeto) {
        Set<String> campos = new HashSet<>();
        objeto.fieldNames().forEachRemaining(campos::add);
        return campos;
    }

    private static Set<String> contas(String... apelidos) {
        return Arrays.stream(apelidos).map(AdminUsuariosComBancoRealTest::id).collect(Collectors.toSet());
    }

    private ObjectNode totais(int agendamentos, int avaliacoesFeitas, int avaliacoesRecebidas) {
        return json.createObjectNode().put("agendamentos", agendamentos)
                .put("avaliacoesFeitas", avaliacoesFeitas).put("avaliacoesRecebidas", avaliacoesRecebidas);
    }

    private static String id(String apelido) {
        return CONTAS.get(apelido).id();
    }

    private static String token(String apelido) {
        return CONTAS.get(apelido).token();
    }

    private static String q(String texto) {
        return URLEncoder.encode(texto, StandardCharsets.UTF_8);
    }

    // ---------- o que está no banco ----------

    private record Criada(String id, LocalDateTime quando) {}

    /** A ordem pedida no contrato, calculada aqui e não no SQL: a mais nova primeiro e, no empate, o menor id. */
    private List<String> ordemEsperada() {
        List<Criada> contas = jdbc.query("select id::text, data_criacao from usuario",
                (linha, n) -> new Criada(linha.getString(1), linha.getObject(2, LocalDateTime.class)));
        return contas.stream()
                .sorted(Comparator.comparing(Criada::quando).reversed().thenComparing(Criada::id))
                .map(Criada::id)
                .toList();
    }

    /** A data de criação gravada, no formato em que a API escreve as datas. */
    private String criadaEm(String apelido) {
        LocalDateTime quando = jdbc.queryForObject("select data_criacao from usuario where id = ?::uuid",
                LocalDateTime.class, id(apelido));
        return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(quando);
    }

    /** Todos os documentos gravados, como estão no banco e, os que têm pontuação, também só com os dígitos. */
    private List<String> documentosGravados() {
        List<String> gravados = jdbc.queryForList("""
                select cpf from cliente
                union all select cpf from empresa where cpf is not null
                union all select cnpj from empresa where cnpj is not null
                """, String.class);
        List<String> documentos = new ArrayList<>(gravados);
        gravados.stream().filter(d -> d.contains(".")).map(d -> d.replaceAll("\\D", "")).forEach(documentos::add);
        return documentos;
    }

    // ---------- dados ----------

    /** A API só aceita horários futuros dentro do expediente: agenda no bela para daqui a 3 dias. */
    private String agendar(String cliente, String servico, int hora) throws Exception {
        return esperar(201, "POST", "/api/agendamentos/cliente/" + id(cliente), Map.of(
                "empresaId", id("bela"), "servicoId", servico,
                "dataHoraInicio", hoje.plusDays(3).atTime(hora, 0).toString(), "formaPagamento", "DINHEIRO"),
                token(cliente)).get("id").asText();
    }

    /** Atendimento que já aconteceu: agenda no futuro, leva para o passado e conclui. */
    private String concluido(String cliente, String servico, int hora) throws Exception {
        String agendamento = agendar(cliente, servico, hora);
        jdbc.update("update agendamento set data_hora_inicio = ?, data_hora_fim = ? where id = ?::uuid",
                hoje.minusDays(3).atTime(hora, 0), hoje.minusDays(3).atTime(hora + 1, 0), agendamento);
        esperar(200, "PATCH", "/api/agendamentos/" + agendamento + "/concluir", null, token("bela"));
        return agendamento;
    }

    private void avaliar(String lado, String agendamento, String quem) throws Exception {
        esperar(201, "POST", "/api/avaliacoes/" + lado, Map.of("agendamentoId", agendamento, "nota", 5), token(quem));
    }

    /** A verificação depende de um serviço externo: a tentativa é gravada direto no banco, há tantos dias. */
    private void verificacao(String apelido, String tipo, String status, int diasAtras) {
        LocalDateTime quando = LocalDateTime.now(KiraTimeZone.DEFAULT).minusDays(diasAtras);
        jdbc.update("""
                insert into verificacao_identidade (id, usuario_id, tipo_usuario, tipo_documento, status, motivos,
                  versao_consentimento, consentimento_aceito_em, data_criacao, data_atualizacao)
                values (?, ?::uuid, ?, 'CNH', ?, '[]'::jsonb, 'v1', ?, ?, ?)
                """, UUID.randomUUID(), id(apelido), tipo, status, quando, quando, quando);
    }

    private void comEmail(String apelido, String novoEmail, boolean ativo) {
        jdbc.update("update usuario set email = ?, ativo = ? where id = ?::uuid", novoEmail, ativo, id(apelido));
    }

    // ---------- contas ----------

    private void novaCliente(String apelido, String nome, String contaDeEmail, String cpf) throws Exception {
        esperar(201, "POST", "/api/auth/registro/cliente", Map.of(
                "nome", nome, "email", contaDeEmail, "senha", SENHA, "telefone", "62999990000",
                "cpf", cpf, "dataNascimento", "1995-01-01", "genero", "FEMININO", "endereco", endereco()), null);
        CONTAS.put(apelido, entrar(contaDeEmail));
    }

    private void novoEstudio(String apelido, String nome, String contaDeEmail, String campoDoDocumento,
                             String documento, String tipo) throws Exception {
        Map<String, Object> corpo = new HashMap<>(Map.of(
                "nome", nome, "email", contaDeEmail, "senha", SENHA, "telefone", "62999990001",
                "dataNascimento", "1990-01-01", "descricao", "Cortes", "endereco", endereco(),
                "tipoEstabelecimento", tipo,
                "servicos", List.of(Map.of("nome", "Corte", "preco", "80", "duracao", "60"))));
        corpo.put(campoDoDocumento, documento);
        esperar(201, "POST", "/api/auth/registro/empresa", corpo, null);
        Conta conta = entrar(contaDeEmail);
        List<Map<String, String>> semana = List.of("SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO", "DOMINGO")
                .stream().map(d -> Map.of("diaSemana", d, "horaInicio", "07:00", "horaFim", "22:00")).toList();
        esperar(200, "PUT", "/api/empresas/" + conta.id() + "/disponibilidade", Map.of("dias", semana), conta.token());
        CONTAS.put(apelido, conta);
    }

    private Conta entrar(String contaDeEmail) throws Exception {
        JsonNode login = esperar(200, "POST", "/api/auth/login", Map.of("email", contaDeEmail, "senha", SENHA), null);
        return new Conta(login.get("id").asText(), login.get("token").asText());
    }

    private Map<String, Object> endereco() {
        return Map.of("cep", "74000000", "logradouro", "Rua A", "numero", "1",
                "bairro", "Centro", "cidade", "Goiânia", "estado", "GO");
    }

    // ---------- HTTP ----------

    private HttpResponse<String> chamar(String metodo, String caminho, Object corpo, String token) throws Exception {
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

    private JsonNode esperar(int status, String metodo, String caminho, Object corpo, String token) throws Exception {
        HttpResponse<String> resposta = chamar(metodo, caminho, corpo, token);
        assertEquals(status, resposta.statusCode(), metodo + " " + caminho + " -> " + resposta.body());
        return resposta.body().isBlank() ? json.nullNode() : json.readTree(resposta.body());
    }

    /** O texto da resposta como saiu da API, para procurar o que não pode estar lá. */
    private String cru(String caminho) throws Exception {
        HttpResponse<String> resposta = chamar("GET", caminho, null, tokenDoAdmin);
        assertEquals(200, resposta.statusCode(), caminho + " -> " + resposta.body());
        return resposta.body();
    }
}
