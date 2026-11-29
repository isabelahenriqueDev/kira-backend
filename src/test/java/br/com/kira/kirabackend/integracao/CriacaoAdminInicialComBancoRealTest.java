package br.com.kira.kirabackend.integracao;

import br.com.kira.kirabackend.config.AdminInicialPropriedades;
import br.com.kira.kirabackend.config.CriacaoAdminInicial;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * A conta de admin criada na subida, com as três variáveis do .env e o Postgres de verdade: a conta existe uma
 * vez só, entra pelo login comum e abre as rotas de admin. E o outro lado: o cadastro público não cria admin.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
// Começa a guardar o que é impresso antes de a aplicação subir: o log da subida entra nos testes
@ExtendWith(OutputCaptureExtension.class)
class CriacaoAdminInicialComBancoRealTest {

    private static final String EMAIL_DO_ADMIN = "admin.kira@example.com";
    private static final String NOME_DO_ADMIN = "Admin Kira";
    private static final String SENHA_DO_ADMIN = "S3nha-do-Admin!";
    private static final String EMAIL_DA_CLIENTE = "mallory@example.com";
    private static final String SENHA_DA_CLIENTE = "Senha1234";
    private static final String ROTA_DE_ADMIN = "/api/admin/verificacoes/em-analise";

    @Container
    private static final PostgreSQLContainer<?> BANCO = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configurar(DynamicPropertyRegistry registro) {
        registro.add("spring.datasource.url", BANCO::getJdbcUrl);
        registro.add("spring.datasource.username", BANCO::getUsername);
        registro.add("spring.datasource.password", BANCO::getPassword);
        registro.add("jwt.secret", () -> "segredo-usado-so-neste-teste-".repeat(4));
        registro.add("jwt.refresh-expiration", () -> "604800000");
        // Pelos nomes das variáveis do .env, e não por kira.admin.*: o teste passa pela ligação do application.yml
        registro.add("KIRA_ADMIN_EMAIL", () -> EMAIL_DO_ADMIN);
        registro.add("KIRA_ADMIN_NOME", () -> NOME_DO_ADMIN);
        registro.add("KIRA_ADMIN_SENHA", () -> SENHA_DO_ADMIN);
    }

    @LocalServerPort
    private int porta;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private CriacaoAdminInicial criacao;

    @Autowired
    private AdminInicialPropriedades propriedades;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private Validator validator;

    @MockBean
    private JavaMailSender email;

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newHttpClient();

    private static boolean clienteCadastrada;

    // ---------- a conta criada na subida ----------

    @Test
    @DisplayName("Depois da subida, a conta existe uma vez só: uma linha em usuario e uma em admin")
    void contaCriadaNaSubida() {
        assertEquals(1, usuariosComEmail(EMAIL_DO_ADMIN));
        assertEquals(1, adminsComEmail(EMAIL_DO_ADMIN));
        assertEquals(1, contar("select count(*) from admin"));
    }

    @Test
    @DisplayName("A conta nasce ativa, com o nome da variável e a senha só como hash BCrypt")
    void contaAtivaComSenhaEmHash() {
        Map<String, Object> conta = jdbc.queryForMap(
                "select nome, ativo, senha_hash from usuario where email = ?", EMAIL_DO_ADMIN);

        assertEquals(NOME_DO_ADMIN, conta.get("nome"));
        assertEquals(Boolean.TRUE, conta.get("ativo"));
        String hash = (String) conta.get("senha_hash");
        assertTrue(hash.startsWith("$2a$10$"), hash);
        assertTrue(passwordEncoder.matches(SENHA_DO_ADMIN, hash));
    }

    @Test
    @DisplayName("No log da subida, a criação aparece com o e-mail mascarado, sem a senha e sem o e-mail inteiro")
    void logDaSubida(CapturedOutput saida) {
        String impresso = saida.getAll();

        assertTrue(impresso.contains("Conta de admin criada: ad***@example.com"), impresso);
        assertFalse(impresso.contains(SENHA_DO_ADMIN), impresso);
        assertFalse(impresso.contains(EMAIL_DO_ADMIN), impresso);
    }

    @Test
    @DisplayName("O admin entra pelo login comum e recebe o tipo ADMIN")
    void loginDevolveTipoAdmin() throws Exception {
        JsonNode login = entrar(EMAIL_DO_ADMIN, SENHA_DO_ADMIN);

        assertEquals("ADMIN", login.get("tipo").asText());
        assertEquals(NOME_DO_ADMIN, login.get("nome").asText());
        assertEquals(EMAIL_DO_ADMIN, login.get("email").asText());
    }

    @Test
    @DisplayName("Com o token do admin, a rota de admin responde 200")
    void tokenDoAdminAbreRotaDeAdmin() throws Exception {
        String token = entrar(EMAIL_DO_ADMIN, SENHA_DO_ADMIN).get("token").asText();

        JsonNode emAnalise = esperar(200, "GET", ROTA_DE_ADMIN, null, token);

        assertTrue(emAnalise.isArray(), emAnalise.toString());
    }

    // ---------- não duplica ----------

    @Test
    @DisplayName("Rodar a criação de novo não cria a segunda linha nem troca a senha gravada")
    void rodarDeNovoNaoDuplica() {
        String hashAntes = hashDoAdmin();

        criacao.run(new DefaultApplicationArguments());

        assertEquals(1, usuariosComEmail(EMAIL_DO_ADMIN));
        assertEquals(1, contar("select count(*) from admin"));
        assertEquals(hashAntes, hashDoAdmin());
    }

    @Test
    @DisplayName("Duas subidas ao mesmo tempo: a que perde a corrida é recusada pelo banco, não derruba a API e não duplica a conta")
    void corridaEntreDuasSubidas(CapturedOutput saida) {
        // A outra instância consultou antes de a primeira gravar: não vê a conta e tenta criar a mesma
        UsuarioRepository semVerAConta = mock(UsuarioRepository.class, delegatesTo(usuarioRepository));
        doReturn(Optional.empty()).when(semVerAConta).findByEmailIgnoreCase(EMAIL_DO_ADMIN);
        CriacaoAdminInicial outraInstancia =
                new CriacaoAdminInicial(propriedades, semVerAConta, passwordEncoder, validator);

        assertDoesNotThrow(() -> outraInstancia.run(new DefaultApplicationArguments()));

        verify(semVerAConta).save(any());
        assertEquals(1, usuariosComEmail(EMAIL_DO_ADMIN));
        assertEquals(1, contar("select count(*) from admin"));
        assertTrue(saida.getAll().contains("Conta de admin não criada: o banco recusou a gravação de ad***@example.com"),
                saida.getAll());
    }

    // ---------- nada de cadastro público de admin ----------

    @Test
    @DisplayName("Cadastro público com campos de admin a mais cria só uma cliente")
    void cadastroPublicoNaoCriaAdmin() throws Exception {
        JsonNode login = entrarComoClienteQueTentouVirarAdmin();

        assertEquals("CLIENTE", login.get("tipo").asText());
        assertEquals(1, contar("select count(*) from cliente c join usuario u on u.id = c.id where u.email = ?",
                EMAIL_DA_CLIENTE));
        assertEquals(0, adminsComEmail(EMAIL_DA_CLIENTE));
        assertEquals(1, contar("select count(*) from admin"));
    }

    @Test
    @DisplayName("O token dessa cliente recebe 403 em /api/admin, exista a rota ou não")
    void tokenDaClienteRecebe403NasRotasDeAdmin() throws Exception {
        String token = entrarComoClienteQueTentouVirarAdmin().get("token").asText();

        esperar(403, "GET", ROTA_DE_ADMIN, null, token);
        esperar(403, "GET", "/api/admin/rota-que-nao-existe", null, token);
    }

    /** Cadastra a cliente uma vez só (os dois testes usam a mesma, sem depender da ordem) e devolve o login dela. */
    private JsonNode entrarComoClienteQueTentouVirarAdmin() throws Exception {
        if (!clienteCadastrada) {
            Map<String, Object> cadastro = new HashMap<>(Map.of(
                    "nome", "Mallory", "email", EMAIL_DA_CLIENTE, "senha", SENHA_DA_CLIENTE,
                    "telefone", "62999990000", "cpf", "52998224725", "dataNascimento", "1995-01-01",
                    "genero", "FEMININO",
                    "endereco", Map.of("cep", "74000000", "logradouro", "Rua A", "numero", "1",
                            "bairro", "Centro", "cidade", "Goiania", "estado", "GO")));
            // O que alguém mandaria para tentar virar admin: o cadastro não tem esses campos
            cadastro.put("tipo", "ADMIN");
            cadastro.put("nivelAcesso", "TOTAL");
            cadastro.put("admin", true);
            cadastro.put("roles", List.of("ROLE_ADMIN"));
            esperar(201, "POST", "/api/auth/registro/cliente", cadastro, null);
            clienteCadastrada = true;
        }
        return entrar(EMAIL_DA_CLIENTE, SENHA_DA_CLIENTE);
    }

    // ---------- banco ----------

    private int contar(String consulta, Object... parametros) {
        Integer total = jdbc.queryForObject(consulta, Integer.class, parametros);
        return total == null ? 0 : total;
    }

    private int usuariosComEmail(String emailDaConta) {
        return contar("select count(*) from usuario where email = ?", emailDaConta);
    }

    private int adminsComEmail(String emailDaConta) {
        return contar("select count(*) from admin a join usuario u on u.id = a.id where u.email = ?", emailDaConta);
    }

    private String hashDoAdmin() {
        return jdbc.queryForObject("select senha_hash from usuario where email = ?", String.class, EMAIL_DO_ADMIN);
    }

    // ---------- HTTP ----------

    private JsonNode entrar(String emailDaConta, String senha) throws Exception {
        return esperar(200, "POST", "/api/auth/login", Map.of("email", emailDaConta, "senha", senha), null);
    }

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
