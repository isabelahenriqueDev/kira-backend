package br.com.kira.kirabackend.integracao;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.TokenRecuperacaoSenha;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.dto.request.AdminNovaSenhaRequest;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.service.AdminContaService;
import br.com.kira.kirabackend.util.KiraTimeZone;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.sql.DataSource;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Bloqueio, desbloqueio e troca de senha pelo admin, de ponta a ponta pela API e com o Postgres de verdade:
 * o que cada ação tira ou devolve do acesso da conta, e o que uma ação recusada não pode mudar.
 * Cada cenário cria as próprias contas e o arquivo inteiro fica bem abaixo de 20 logins recusados, que é o
 * limite por IP (kira.security.rate-limit): um cenário não deixa o seguinte com 429.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@ExtendWith(OutputCaptureExtension.class)
class AdminContaComBancoRealTest {

    private static final String SENHA = "Senha1234";
    private static final String SENHA_DO_ADMIN = "SenhaDoAdmin99";
    private static final String SENHA_NOVA = "DefinidaPeloAdmin77";
    /** Rota que só responde para quem está logada: mostra se o token ainda vale. */
    private static final String ROTA_LOGADA = "/api/perfil/dados";
    private static final String CONTA_EXCLUIDA = "Conta excluída";

    @Container
    private static final PostgreSQLContainer<?> BANCO = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configurar(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", BANCO::getJdbcUrl);
        registro.add("spring.datasource.username", BANCO::getUsername);
        registro.add("spring.datasource.password", BANCO::getPassword);
        registro.add("jwt.secret", () -> "segredo-usado-so-neste-teste-".repeat(4));
        registro.add("jwt.refresh-expiration", () -> "604800000");
        // A verificação periódica das conexões fica para daqui a 1 hora: nestes testes, quem fecha o chat
        // é a ação do admin, e nenhum deles passa por acaso
        registro.add("kira.websocket.verificacao-ms", () -> "3600000");
    }

    @LocalServerPort
    private int porta;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private AdminContaService contaService;

    @Autowired
    private PlatformTransactionManager transacoes;

    @MockBean
    private JavaMailSender email;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();
    private StompSession aberta;

    private record Conta(String id, String email, String token, String refreshToken) {}

    /** Um estúdio com horário aberto, o serviço dele e uma cliente para agendar. */
    private record Agenda(Conta estudio, String servico, Conta cliente) {}

    /** Como fica o agendamento no banco: o que o bloqueio do estúdio não pode mudar. */
    private record Gravado(String status, LocalDateTime inicio, LocalDateTime fim) {}

    private record Conexao(StompSession sessao, CompletableFuture<String> recusa) {}

    private static Conta admin;
    private static int cpfsUsados;

    @BeforeEach
    void prepararAdmin() throws Exception {
        if (admin == null) {
            admin = novoAdmin("admin-principal");
        }
    }

    // Se um teste falhar, a conexão não fica aberta depois de o banco ser desligado
    @AfterEach
    void fecharConexao() {
        if (aberta != null && aberta.isConnected()) {
            aberta.disconnect();
        }
    }

    // ---------- bloquear ----------

    @Test
    @DisplayName("Conta bloqueada não entra mais: o login passa a responder 401")
    void bloqueioImpedeOLogin() throws Exception {
        Conta ana = novaCliente("ana-bloqueada");

        bloquear(ana);

        assertEquals(401, entrar(ana.email(), SENHA).statusCode());
        assertFalse(ativa(ana));
    }

    @Test
    @DisplayName("O token que a conta já tinha deixa de valer na hora do bloqueio")
    void bloqueioDerrubaOToken() throws Exception {
        Conta bia = novaCliente("bia-com-token");
        esperar(200, "GET", ROTA_LOGADA, null, bia.token());

        bloquear(bia);

        esperar(401, "GET", ROTA_LOGADA, null, bia.token());
    }

    @Test
    @DisplayName("O refresh token da conta bloqueada é recusado e a linha dele sai do banco")
    void bloqueioDerrubaORefresh() throws Exception {
        Conta carol = novaCliente("carol-com-refresh");
        assertEquals(1, linhas("refresh_token", carol));

        bloquear(carol);

        esperar(400, "POST", "/api/auth/refresh", Map.of("refreshToken", carol.refreshToken()), null);
        assertEquals(0, linhas("refresh_token", carol));
    }

    @Test
    @DisplayName("O chat aberto da conta bloqueada é fechado na hora, sem o app tentar reconectar")
    void bloqueioFechaOChat() throws Exception {
        Conta duda = novaCliente("duda-no-chat");
        Conexao conexao = conectar(duda.token());

        bloquear(duda);

        // Não começa com "Token": o app não renova a sessão para reconectar
        assertEquals("Conta desativada", conexao.recusa().get(5, TimeUnit.SECONDS));
        esperarFechar(conexao.sessao());
    }

    @Test
    @DisplayName("Estúdio bloqueado sai da vitrine")
    void estudioBloqueadoSaiDaVitrine() throws Exception {
        Conta estudio = novoEstudio("estudio-vitrine");
        assertTrue(naVitrine(estudio));

        bloquear(estudio);

        assertFalse(naVitrine(estudio));
        esperar(404, "GET", "/api/studios/" + estudio.id(), null, null);
    }

    @Test
    @DisplayName("Estúdio bloqueado não recebe agendamento novo, e os que já existiam continuam como estavam")
    void estudioBloqueadoNaoRecebeAgendamento() throws Exception {
        Agenda agenda = novaAgenda("estudio-agenda", "elis-agenda");
        String pendente = agendar(agenda, 9);
        String confirmado = agendar(agenda, 11);
        esperar(200, "PATCH", "/api/agendamentos/" + confirmado + "/confirmar", null, agenda.estudio().token());
        Gravado pendenteAntes = gravado(pendente);
        Gravado confirmadoAntes = gravado(confirmado);

        bloquear(agenda.estudio());

        JsonNode recusa = esperar(404, "POST", "/api/agendamentos/cliente/" + agenda.cliente().id(),
                corpoDoAgendamento(agenda, 15), agenda.cliente().token());
        assertEquals("Empresa não encontrada", recusa.get("mensagem").asText());
        // O bloqueio é reversível: nada é cancelado
        assertEquals(new Gravado("PENDENTE", pendenteAntes.inicio(), pendenteAntes.fim()), gravado(pendente));
        assertEquals(new Gravado("CONFIRMADO", confirmadoAntes.inicio(), confirmadoAntes.fim()), gravado(confirmado));
        assertEquals(2, jdbc.queryForObject("select count(*) from agendamento where empresa_id = ?::uuid",
                Integer.class, agenda.estudio().id()));
    }

    @Test
    @DisplayName("Bloquear uma conta não derruba a sessão de outra conta nem a do admin")
    void bloqueioSoAtingeAContaAlvo() throws Exception {
        Conta alvo = novaCliente("fabi-alvo");
        Conta outra = novaCliente("gabi-outra");

        bloquear(alvo);

        esperar(200, "GET", ROTA_LOGADA, null, outra.token());
        assertEquals(1, linhas("refresh_token", outra));
        assertEquals(1, linhas("refresh_token", admin));
        assertTrue(ativa(outra));
        assertTrue(ativa(admin));
    }

    // ---------- desbloquear ----------

    @Test
    @DisplayName("Conta desbloqueada volta a entrar com a senha que já tinha")
    void desbloqueadaEntraComAMesmaSenha() throws Exception {
        Conta helo = novaCliente("helo-desbloqueada");
        String senhaGravada = hash(helo);
        bloquear(helo);
        assertEquals(401, entrar(helo.email(), SENHA).statusCode());

        desbloquear(helo);

        assertEquals(200, entrar(helo.email(), SENHA).statusCode());
        assertTrue(ativa(helo));
        assertEquals(senhaGravada, hash(helo));
    }

    @Test
    @DisplayName("Estúdio desbloqueado volta à vitrine e a receber agendamento")
    void estudioDesbloqueadoVoltaAVitrine() throws Exception {
        Agenda agenda = novaAgenda("estudio-de-volta", "iris-de-volta");
        bloquear(agenda.estudio());
        assertFalse(naVitrine(agenda.estudio()));

        desbloquear(agenda.estudio());

        assertTrue(naVitrine(agenda.estudio()));
        assertEquals("PENDENTE", gravado(agendar(agenda, 10)).status());
    }

    // ---------- trocar a senha ----------

    @Test
    @DisplayName("Depois da troca, a senha antiga dá 401 e a nova entra")
    void senhaAntigaParaDeValer() throws Exception {
        Conta julia = novaCliente("julia-senha");

        trocarSenha(julia, SENHA_NOVA);

        assertEquals(401, entrar(julia.email(), SENHA).statusCode());
        assertEquals(200, entrar(julia.email(), SENHA_NOVA).statusCode());
    }

    @Test
    @DisplayName("A senha nova fica gravada com BCrypt, com o momento da troca em segundos inteiros")
    void senhaGravadaComBcrypt() throws Exception {
        Conta kelly = novaCliente("kelly-bcrypt");
        String antes = hash(kelly);

        trocarSenha(kelly, SENHA_NOVA);

        String gravada = hash(kelly);
        assertTrue(gravada.matches("\\$2[aby]\\$10\\$.{53}"), gravada);
        assertTrue(passwordEncoder.matches(SENHA_NOVA, gravada));
        assertFalse(passwordEncoder.matches(SENHA, gravada));
        assertNotEquals(antes, gravada);
        LocalDateTime alteradaEm = jdbc.queryForObject("select senha_alterada_em from usuario where id = ?::uuid",
                LocalDateTime.class, kelly.id());
        assertNotNull(alteradaEm);
        assertEquals(0, alteradaEm.getNano());
    }

    @Test
    @DisplayName("A troca derruba as sessões abertas: o token emitido antes e o refresh antigo deixam de valer")
    void trocaDerrubaAsSessoes() throws Exception {
        Conta lara = novaCliente("lara-sessoes");
        esperar(200, "GET", ROTA_LOGADA, null, lara.token());
        esperarVirarOSegundo();

        trocarSenha(lara, SENHA_NOVA);

        esperar(401, "GET", ROTA_LOGADA, null, lara.token());
        esperar(400, "POST", "/api/auth/refresh", Map.of("refreshToken", lara.refreshToken()), null);
        assertEquals(0, linhas("refresh_token", lara));
        // Quem entra com a senha nova tem uma sessão que vale
        JsonNode sessaoNova = json.readTree(entrar(lara.email(), SENHA_NOVA).body());
        esperar(200, "GET", ROTA_LOGADA, null, sessaoNova.get("token").asText());
    }

    @Test
    @DisplayName("A troca apaga os links de recuperação pendentes: o link antigo não troca a senha de novo")
    void trocaApagaLinksDeRecuperacao() throws Exception {
        Conta malu = novaCliente("malu-com-link");
        // Link de recuperação com valor conhecido: o banco guarda só o hash, como os de verdade
        jdbc.update("insert into token_recuperacao_senha (id, token, usuario_id, data_expiracao, usado) "
                        + "values (gen_random_uuid(), ?, ?, ?, false)",
                TokenRecuperacaoSenha.hashDoToken("link-pedido-antes"), UUID.fromString(malu.id()),
                LocalDateTime.now(KiraTimeZone.DEFAULT).plusMinutes(15));

        trocarSenha(malu, SENHA_NOVA);

        assertEquals(0, linhas("token_recuperacao_senha", malu));
        esperar(400, "POST", "/api/auth/redefinir-senha",
                Map.of("token", "link-pedido-antes", "novaSenha", "SenhaDoLinkAntigo1"), null);
        assertTrue(passwordEncoder.matches(SENHA_NOVA, hash(malu)));
    }

    @Test
    @DisplayName("A troca de senha fecha na hora o chat aberto da conta")
    void trocaFechaOChat() throws Exception {
        Conta nina = novaCliente("nina-no-chat");
        Conexao conexao = conectar(nina.token());

        trocarSenha(nina, SENHA_NOVA);

        assertEquals("Senha trocada", conexao.recusa().get(5, TimeUnit.SECONDS));
        esperarFechar(conexao.sessao());
    }

    @Test
    @DisplayName("Trocar a senha de conta bloqueada não a desbloqueia; depois do desbloqueio, só a senha nova entra")
    void senhaDeContaBloqueada() throws Exception {
        Conta olga = novaCliente("olga-bloqueada-senha");
        bloquear(olga);

        trocarSenha(olga, SENHA_NOVA);

        assertFalse(ativa(olga));
        assertEquals(401, entrar(olga.email(), SENHA_NOVA).statusCode());
        desbloquear(olga);
        assertEquals(401, entrar(olga.email(), SENHA).statusCode());
        assertEquals(200, entrar(olga.email(), SENHA_NOVA).statusCode());
    }

    // ---------- recusas ----------

    @Test
    @DisplayName("Conta de outro administrador: as três ações são recusadas e ela continua igual")
    void outroAdminRecusado() throws Exception {
        Conta outro = novoAdmin("admin-secundario");
        String senhaGravada = hash(outro);

        assertEquals("Não é possível bloquear uma conta de administrador", recusada(outro, "bloquear", null));
        assertEquals("Não é possível desbloquear uma conta de administrador", recusada(outro, "desbloquear", null));
        assertEquals("Não é possível trocar a senha de uma conta de administrador",
                recusada(outro, "senha", novaSenha(SENHA_NOVA)));

        assertTrue(ativa(outro));
        assertEquals(senhaGravada, hash(outro));
        assertEquals(1, linhas("refresh_token", outro));
    }

    @Test
    @DisplayName("O admin não bloqueia a própria conta nem troca a própria senha por aqui")
    void proprioAdminRecusado() throws Exception {
        String senhaGravada = hash(admin);

        assertEquals("Não é possível bloquear uma conta de administrador", recusada(admin, "bloquear", null));
        assertEquals("Não é possível desbloquear uma conta de administrador", recusada(admin, "desbloquear", null));
        assertEquals("Não é possível trocar a senha de uma conta de administrador",
                recusada(admin, "senha", novaSenha(SENHA_NOVA)));

        assertTrue(ativa(admin));
        assertEquals(senhaGravada, hash(admin));
        assertEquals(200, entrar(admin.email(), SENHA_DO_ADMIN).statusCode());
    }

    @Test
    @DisplayName("Conta excluída não é reativada pelo desbloqueio: continua desativada e anonimizada")
    void excluidaNaoEReativada() throws Exception {
        Conta paula = contaExcluida("paula-excluida");
        String senhaGravada = hash(paula);

        assertEquals("Conta excluída não pode ser reativada", recusada(paula, "desbloquear", null));

        assertContinuaExcluida(paula, senhaGravada);
        assertEquals(401, entrar(paula.email(), SENHA).statusCode());
    }

    @Test
    @DisplayName("Conta excluída não é bloqueada: não vira uma conta que o admin possa desbloquear")
    void excluidaNaoEBloqueada() throws Exception {
        Conta quel = contaExcluida("quel-excluida");
        String senhaGravada = hash(quel);

        assertEquals("Conta excluída não pode ser bloqueada", recusada(quel, "bloquear", null));

        assertContinuaExcluida(quel, senhaGravada);
    }

    @Test
    @DisplayName("Conta excluída não recebe senha nova: ninguém passa a ter como entrar nela")
    void excluidaNaoRecebeSenha() throws Exception {
        Conta rita = contaExcluida("rita-excluida");
        String senhaGravada = hash(rita);

        assertEquals("Conta excluída não pode ter a senha trocada", recusada(rita, "senha", novaSenha(SENHA_NOVA)));

        assertContinuaExcluida(rita, senhaGravada);
        assertNull(jdbc.queryForObject("select senha_alterada_em from usuario where id = ?::uuid",
                LocalDateTime.class, rita.id()));
    }

    @Test
    @DisplayName("Bloquear duas vezes: a segunda é recusada e a conta continua bloqueada")
    void bloquearDuasVezes() throws Exception {
        Conta sara = novaCliente("sara-duas-vezes");
        bloquear(sara);

        assertEquals("Esta conta já está bloqueada", recusada(sara, "bloquear", null));

        assertFalse(ativa(sara));
    }

    @Test
    @DisplayName("Desbloquear quem não está bloqueada é recusado e a conta continua ativa")
    void desbloquearQuemNaoEstaBloqueada() throws Exception {
        Conta tais = novaCliente("tais-ativa");

        assertEquals("Esta conta não está bloqueada", recusada(tais, "desbloquear", null));

        assertTrue(ativa(tais));
        esperar(200, "GET", ROTA_LOGADA, null, tais.token());
    }

    @Test
    @DisplayName("Conta que não existe: 404 nas três ações")
    void contaInexistente() throws Exception {
        String base = "/api/admin/usuarios/" + UUID.randomUUID();

        for (JsonNode erro : List.of(
                esperar(404, "PATCH", base + "/bloquear", null, admin.token()),
                esperar(404, "PATCH", base + "/desbloquear", null, admin.token()),
                esperar(404, "PATCH", base + "/senha", novaSenha(SENHA_NOVA), admin.token()))) {
            assertEquals("RECURSO_NAO_ENCONTRADO", erro.get("erro").asText());
            assertEquals("Usuário não encontrado", erro.get("mensagem").asText());
        }
    }

    // ---------- ao mesmo tempo ----------

    @Test
    @DisplayName("Bloqueios da mesma conta ao mesmo tempo: um vale e os outros recebem 400")
    void bloqueiosAoMesmoTempo() throws Exception {
        Conta uli = novaCliente("uli-ao-mesmo-tempo");
        List<CompletableFuture<HttpResponse<String>>> pedidos = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            pedidos.add(http.sendAsync(pedido("PATCH", rota(uli, "bloquear"), null, admin.token()),
                    HttpResponse.BodyHandlers.ofString()));
        }

        List<Integer> respostas = new ArrayList<>();
        for (CompletableFuture<HttpResponse<String>> pedido : pedidos) {
            respostas.add(pedido.get(10, TimeUnit.SECONDS).statusCode());
        }

        assertEquals(List.of(204, 400, 400, 400), respostas.stream().sorted().toList());
        assertFalse(ativa(uli));
    }

    @Test
    @DisplayName("Troca de senha que chega no meio da exclusão da conta espera e é recusada: a conta fica excluída")
    void senhaNoMeioDaExclusao() throws Exception {
        Conta vera = novaCliente("vera-saindo");
        String senhaGravada = hash(vera);
        String emailAnonimo = Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + vera.id();
        HttpResponse<String> resposta;

        // O UPDATE que a exclusão da conta faz na linha do usuário, ainda sem commit
        try (Connection exclusao = dataSource.getConnection()) {
            exclusao.setAutoCommit(false);
            try (PreparedStatement anonimizar = exclusao.prepareStatement(
                    "update usuario set nome = ?, email = ?, ativo = false where id = ?::uuid")) {
                anonimizar.setString(1, CONTA_EXCLUIDA);
                anonimizar.setString(2, emailAnonimo);
                anonimizar.setString(3, vera.id());
                anonimizar.executeUpdate();
            }
            CompletableFuture<HttpResponse<String>> troca = http.sendAsync(
                    pedido("PATCH", rota(vera, "senha"), novaSenha(SENHA_NOVA), admin.token()),
                    HttpResponse.BodyHandlers.ofString());
            // Só segue quando o pedido do admin já está parado na trava da linha
            await().atMost(Duration.ofSeconds(5)).pollInterval(Duration.ofMillis(50))
                    .until(() -> jdbc.queryForObject(
                            "select count(*) from pg_stat_activity where wait_event_type = 'Lock'", Integer.class) > 0);
            exclusao.commit();
            resposta = troca.get(10, TimeUnit.SECONDS);
        }

        // Sem a trava, a troca gravaria por cima o nome, o e-mail e o ativo = true lidos antes da exclusão
        assertEquals(400, resposta.statusCode(), resposta.body());
        assertEquals("Conta excluída não pode ter a senha trocada",
                json.readTree(resposta.body()).get("mensagem").asText());
        assertEquals(emailAnonimo, jdbc.queryForObject("select email from usuario where id = ?::uuid",
                String.class, vera.id()));
        assertFalse(ativa(vera));
        assertEquals(senhaGravada, hash(vera));
    }

    // Os três testes abaixo fazem o papel de uma gravação da própria conta (edição do perfil, troca de foto) que
    // leu os dados antes da ação do admin e só grava depois. Sem a versão na conta, essa gravação levava junto
    // o ativo = true e a senha de antes, e desfazia o que o admin tinha acabado de fazer

    @Test
    @DisplayName("Edição da conta que leu os dados antes do bloqueio é recusada ao gravar: a conta continua bloqueada")
    void gravacaoAntigaNaoDesfazOBloqueio() throws Exception {
        Conta zeca = novaCliente("zeca-editando");
        UUID id = UUID.fromString(zeca.id());
        TransactionTemplate edicao = new TransactionTemplate(transacoes);

        assertThrows(OptimisticLockingFailureException.class, () -> edicao.executeWithoutResult(status -> {
            Usuario lida = usuarioRepository.findById(id).orElseThrow();
            lida.setTelefone("62900000001");
            bloquearNoMeio(zeca);
        }));

        assertFalse(ativa(zeca));
        // Nada da edição recusada foi gravado
        assertNotEquals("62900000001",
                jdbc.queryForObject("select telefone from usuario where id = ?::uuid", String.class, zeca.id()));
        assertEquals(401, entrar(zeca.email(), SENHA).statusCode());
    }

    @Test
    @DisplayName("Edição da conta que leu os dados antes da troca de senha é recusada: a senha do admin continua valendo")
    void gravacaoAntigaNaoDesfazATrocaDeSenha() throws Exception {
        Conta abel = novaCliente("abel-editando");
        UUID id = UUID.fromString(abel.id());
        TransactionTemplate edicao = new TransactionTemplate(transacoes);

        assertThrows(OptimisticLockingFailureException.class, () -> edicao.executeWithoutResult(status -> {
            Usuario lida = usuarioRepository.findById(id).orElseThrow();
            lida.setTelefone("62900000002");
            try {
                esperar(204, "PATCH", rota(abel, "senha"), novaSenha(SENHA_NOVA), admin.token());
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }));

        assertTrue(passwordEncoder.matches(SENHA_NOVA, hash(abel)));
        assertEquals(401, entrar(abel.email(), SENHA).statusCode());
        assertEquals(200, entrar(abel.email(), SENHA_NOVA).statusCode());
    }

    @Test
    @DisplayName("Conta lida antes do bloqueio e gravada depois, fora de transação (troca de foto), também é recusada")
    void contaLidaAntesNaoDesfazOBloqueio() throws Exception {
        Conta bento = novaCliente("bento-trocando-foto");
        Usuario lida = usuarioRepository.findById(UUID.fromString(bento.id())).orElseThrow();

        esperar(204, "PATCH", rota(bento, "bloquear"), null, admin.token());
        lida.setFotoUrl("foto-enviada-antes-do-bloqueio.jpg");

        assertThrows(OptimisticLockingFailureException.class, () -> usuarioRepository.save(lida));
        assertFalse(ativa(bento));
    }

    private void bloquearNoMeio(Conta conta) {
        try {
            esperar(204, "PATCH", rota(conta, "bloquear"), null, admin.token());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    // ---------- quem pode e o que fica no log ----------

    @Test
    @DisplayName("O serviço recusa quem não é admin mesmo fora da rota /api/admin")
    void servicoRecusaQuemNaoEAdmin() throws Exception {
        Conta alvo = novaCliente("wanda-alvo");
        UUID alvoId = UUID.fromString(alvo.id());
        Usuario cliente = usuarioRepository.findById(UUID.fromString(novaCliente("xuxa-comum").id())).orElseThrow();
        AdminNovaSenhaRequest senha = new AdminNovaSenhaRequest(SENHA_NOVA);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(cliente, null, cliente.getAuthorities()));

        try {
            assertThrows(AccessDeniedException.class, () -> contaService.bloquear(alvoId, cliente));
            assertThrows(AccessDeniedException.class, () -> contaService.desbloquear(alvoId, cliente));
            assertThrows(AccessDeniedException.class, () -> contaService.trocarSenha(alvoId, senha, cliente));
        } finally {
            SecurityContextHolder.clearContext();
        }

        assertTrue(ativa(alvo));
        assertTrue(passwordEncoder.matches(SENHA, hash(alvo)));
    }

    @Test
    @DisplayName("A senha nova não aparece em nada do que a aplicação imprime nem na resposta, aceita ou recusada")
    void senhaNaoApareceNaSaida(CapturedOutput saida) throws Exception {
        Conta yara = novaCliente("yara-sem-vazar");
        String aceita = "SegredoAceito-" + UUID.randomUUID();
        String recusadaPelaRegra = "SegredoRecusado-" + UUID.randomUUID();
        String recusadaNaValidacao = "SegredoLongo-" + "x".repeat(70);
        int inicio = saida.getAll().length();

        HttpResponse<String> trocada = chamar("PATCH", rota(yara, "senha"), novaSenha(aceita), admin.token());
        HttpResponse<String> regra = chamar("PATCH", rota(admin, "senha"), novaSenha(recusadaPelaRegra), admin.token());
        HttpResponse<String> validacao = chamar("PATCH", rota(yara, "senha"), novaSenha(recusadaNaValidacao),
                admin.token());

        assertEquals(List.of(204, 400, 400),
                List.of(trocada.statusCode(), regra.statusCode(), validacao.statusCode()));
        String impresso = saida.getAll().substring(inicio);
        // A trilha da ação saiu no log (a captura está valendo), só com os ids
        String trilha = "Senha trocada pelo admin: admin=" + admin.id() + " conta=" + yara.id();
        assertTrue(impresso.contains(trilha), impresso);
        for (String texto : List.of(impresso, trocada.body(), regra.body(), validacao.body())) {
            assertFalse(texto.contains("SegredoAceito"), texto);
            assertFalse(texto.contains("SegredoRecusado"), texto);
            assertFalse(texto.contains("SegredoLongo"), texto);
        }
        assertFalse(impresso.contains(yara.email()), impresso);
        assertFalse(impresso.contains(hash(yara)), impresso);
    }

    // ---------- ações do admin ----------

    private static String rota(Conta conta, String acao) {
        return "/api/admin/usuarios/" + conta.id() + "/" + acao;
    }

    private static Map<String, String> novaSenha(String senha) {
        return Map.of("novaSenha", senha);
    }

    private void bloquear(Conta conta) throws Exception {
        esperar(204, "PATCH", rota(conta, "bloquear"), null, admin.token());
    }

    private void desbloquear(Conta conta) throws Exception {
        esperar(204, "PATCH", rota(conta, "desbloquear"), null, admin.token());
    }

    private void trocarSenha(Conta conta, String senha) throws Exception {
        esperar(204, "PATCH", rota(conta, "senha"), novaSenha(senha), admin.token());
    }

    /** A ação é recusada pela regra (400) e devolve a mensagem. */
    private String recusada(Conta conta, String acao, Object corpo) throws Exception {
        JsonNode erro = esperar(400, "PATCH", rota(conta, acao), corpo, admin.token());
        assertEquals("REGRA_DE_NEGOCIO", erro.get("erro").asText());
        return erro.get("mensagem").asText();
    }

    // ---------- banco ----------

    private boolean ativa(Conta conta) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select ativo from usuario where id = ?::uuid",
                Boolean.class, conta.id()));
    }

    private String hash(Conta conta) {
        return jdbc.queryForObject("select senha_hash from usuario where id = ?::uuid", String.class, conta.id());
    }

    private int linhas(String tabela, Conta conta) {
        return jdbc.queryForObject("select count(*) from " + tabela + " where usuario_id = ?::uuid",
                Integer.class, conta.id());
    }

    private Gravado gravado(String agendamento) {
        return jdbc.queryForObject(
                "select status, data_hora_inicio, data_hora_fim from agendamento where id = ?::uuid",
                (linha, n) -> new Gravado(linha.getString(1),
                        linha.getTimestamp(2).toLocalDateTime(), linha.getTimestamp(3).toLocalDateTime()),
                agendamento);
    }

    /** Depois da ação recusada, a conta segue como a exclusão deixou: desativada, sem nome nem e-mail de verdade. */
    private void assertContinuaExcluida(Conta conta, String senhaGravada) {
        Map<String, Object> linha = jdbc.queryForMap(
                "select nome, email, ativo, senha_hash from usuario where id = ?::uuid", conta.id());
        assertEquals(false, linha.get("ativo"));
        assertEquals(CONTA_EXCLUIDA, linha.get("nome"));
        assertEquals(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + conta.id(), linha.get("email"));
        assertEquals(senhaGravada, linha.get("senha_hash"));
        assertEquals(0, linhas("refresh_token", conta));
    }

    // ---------- contas ----------

    /** A criação automática do admin na subida é de outra parte: aqui ele entra direto no banco. */
    private Conta novoAdmin(String nome) throws Exception {
        Admin conta = new Admin();
        conta.setNome(nome);
        conta.setEmail(nome + "@example.com");
        conta.setSenhaHash(passwordEncoder.encode(SENHA_DO_ADMIN));
        usuarioRepository.save(conta);
        return sessao(conta.getEmail(), SENHA_DO_ADMIN);
    }

    private Conta novaCliente(String nome) throws Exception {
        String conta = nome + "@example.com";
        esperar(201, "POST", "/api/auth/registro/cliente", Map.of(
                "nome", nome, "email", conta, "senha", SENHA, "telefone", "62999990000",
                "cpf", proximoCpf(), "dataNascimento", "1995-01-01", "genero", "FEMININO",
                "endereco", Map.of("cep", "74000000", "logradouro", "Rua A", "numero", "1",
                        "bairro", "Centro", "cidade", "Goiania", "estado", "GO")), null);
        return sessao(conta, SENHA);
    }

    private Conta novoEstudio(String nome) throws Exception {
        String conta = nome + "@example.com";
        esperar(201, "POST", "/api/auth/registro/empresa", Map.of(
                "nome", nome, "email", conta, "senha", SENHA, "telefone", "62999990001",
                "cpf", proximoCpf(), "dataNascimento", "1990-01-01", "especialidades", List.of("Cabelo"),
                "servicos", List.of(Map.of("nome", "Corte", "preco", "50", "duracao", "60")),
                "tipoEstabelecimento", "AUTONOMA"), null);
        return sessao(conta, SENHA);
    }

    private Agenda novaAgenda(String nomeDoEstudio, String nomeDaCliente) throws Exception {
        Conta estudio = novoEstudio(nomeDoEstudio);
        List<Map<String, String>> semana = List.of("SEGUNDA", "TERCA", "QUARTA", "QUINTA", "SEXTA", "SABADO", "DOMINGO")
                .stream().map(d -> Map.of("diaSemana", d, "horaInicio", "07:00", "horaFim", "22:00")).toList();
        esperar(200, "PUT", "/api/empresas/" + estudio.id() + "/disponibilidade", Map.of("dias", semana),
                estudio.token());
        String servico = esperar(200, "GET", "/api/empresas/" + estudio.id() + "/servicos", null, estudio.token())
                .get(0).get("id").asText();
        return new Agenda(estudio, servico, novaCliente(nomeDaCliente));
    }

    /** Conta excluída pela própria pessoa, pela rota de verdade (LGPD). Guarda o e-mail que ela tinha. */
    private Conta contaExcluida(String nome) throws Exception {
        Conta conta = novaCliente(nome);
        esperar(204, "DELETE", "/api/perfil", Map.of("senha", SENHA), conta.token());
        return conta;
    }

    /** A API só aceita horário futuro dentro do expediente: agenda para daqui a 3 dias, na hora pedida. */
    private Map<String, Object> corpoDoAgendamento(Agenda agenda, int hora) {
        LocalDateTime inicio = LocalDate.now(KiraTimeZone.DEFAULT).plusDays(3).atTime(hora, 0);
        return Map.of("empresaId", agenda.estudio().id(), "servicoId", agenda.servico(),
                "dataHoraInicio", inicio.toString(), "formaPagamento", "DINHEIRO");
    }

    private String agendar(Agenda agenda, int hora) throws Exception {
        return esperar(201, "POST", "/api/agendamentos/cliente/" + agenda.cliente().id(),
                corpoDoAgendamento(agenda, hora), agenda.cliente().token()).get("id").asText();
    }

    private boolean naVitrine(Conta estudio) throws Exception {
        for (JsonNode item : esperar(200, "GET", "/api/studios", null, null)) {
            if (estudio.id().equals(item.get("id").asText())) {
                return true;
            }
        }
        return false;
    }

    /** CPF válido e diferente a cada conta: nove dígitos em sequência e os dois verificadores calculados. */
    private static String proximoCpf() {
        String cpf = String.valueOf(520_000_000 + cpfsUsados++);
        cpf += verificador(cpf);
        return cpf + verificador(cpf);
    }

    private static int verificador(String digitos) {
        int soma = 0;
        for (int i = 0; i < digitos.length(); i++) {
            soma += (digitos.charAt(i) - '0') * (digitos.length() + 1 - i);
        }
        int resto = soma * 10 % 11;
        return resto == 10 ? 0 : resto;
    }

    // ---------- sessão ----------

    private HttpResponse<String> entrar(String conta, String senha) throws Exception {
        return chamar("POST", "/api/auth/login", Map.of("email", conta, "senha", senha), null);
    }

    private Conta sessao(String conta, String senha) throws Exception {
        HttpResponse<String> resposta = entrar(conta, senha);
        assertEquals(200, resposta.statusCode(), resposta.body());
        JsonNode login = json.readTree(resposta.body());
        return new Conta(login.get("id").asText(), conta, login.get("token").asText(),
                login.get("refreshToken").asText());
    }

    /**
     * A troca de senha só derruba o token emitido num segundo anterior ao dela (o "iat" do JWT não guarda
     * frações): espera o relógio passar do segundo em que a sessão foi aberta.
     */
    private static void esperarVirarOSegundo() {
        long segundoDoLogin = Instant.now().getEpochSecond();
        await().atMost(Duration.ofSeconds(3)).pollInterval(Duration.ofMillis(20))
                .until(() -> Instant.now().getEpochSecond() > segundoDoLogin);
    }

    private Conexao conectar(String token) throws Exception {
        CompletableFuture<String> recusa = new CompletableFuture<>();
        StompHeaders cabecalhos = new StompHeaders();
        cabecalhos.add("Authorization", "Bearer " + token);
        StompSession sessao = new WebSocketStompClient(new StandardWebSocketClient())
                .connectAsync(URI.create("ws://localhost:" + porta + "/ws"), new WebSocketHttpHeaders(), cabecalhos,
                        new StompSessionHandlerAdapter() {
                            @Override
                            public void handleFrame(StompHeaders frame, Object corpo) {
                                recusa.complete(frame.getFirst("message"));
                            }
                        })
                .get(5, TimeUnit.SECONDS);
        aberta = sessao;
        return new Conexao(sessao, recusa);
    }

    private void esperarFechar(StompSession sessao) {
        await().atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(100))
                .until(() -> !sessao.isConnected());
    }

    // ---------- HTTP ----------

    private HttpRequest pedido(String metodo, String caminho, Object corpo, String token) throws Exception {
        HttpRequest.Builder pedido = HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .header("Content-Type", "application/json")
                .method(metodo, corpo == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(corpo)));
        if (token != null) {
            pedido.header("Authorization", "Bearer " + token);
        }
        return pedido.build();
    }

    private HttpResponse<String> chamar(String metodo, String caminho, Object corpo, String token) throws Exception {
        return http.send(pedido(metodo, caminho, corpo, token), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode esperar(int status, String metodo, String caminho, Object corpo, String token) throws Exception {
        HttpResponse<String> resposta = chamar(metodo, caminho, corpo, token);
        assertEquals(status, resposta.statusCode(), metodo + " " + caminho + " -> " + resposta.body());
        return resposta.body().isBlank() ? json.nullNode() : json.readTree(resposta.body());
    }
}
