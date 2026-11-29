package br.com.kira.kirabackend.config;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class CriacaoAdminInicialTest {

    private static final String EMAIL = "isabela.admin@kira.test";
    private static final String EMAIL_MASCARADO = "is***@kira.test";
    private static final String NOME = "Isabela Admin";
    private static final String SENHA = "S3nha-do-Admin!";
    private static final String HASH_DE_ANTES = "hash-que-ja-estava-no-banco";
    /** Tudo o que a classe escreve no log começa assim. */
    private static final String INICIO_DO_LOG = "Conta de admin";

    private static ValidatorFactory fabrica;
    private static Validator validator;

    @Mock
    private UsuarioRepository usuarioRepository;

    // O codificador de verdade, como no SecurityConfig: os testes conferem o hash que iria para o banco
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(10);

    @BeforeAll
    static void criarValidator() {
        fabrica = Validation.buildDefaultValidatorFactory();
        validator = fabrica.getValidator();
    }

    @AfterAll
    static void fecharValidator() {
        fabrica.close();
    }

    private void subirCom(String email, String nome, String senha) {
        new CriacaoAdminInicial(new AdminInicialPropriedades(email, nome, senha), usuarioRepository, passwordEncoder,
                validator).run(new DefaultApplicationArguments());
    }

    private void semContaCom(String email) {
        when(usuarioRepository.findByEmailIgnoreCase(email)).thenReturn(Optional.empty());
    }

    private void jaExiste(Usuario conta) {
        when(usuarioRepository.findByEmailIgnoreCase(conta.getEmail())).thenReturn(Optional.of(conta));
    }

    private static <T extends Usuario> T contaDeAntes(T conta) {
        conta.setEmail(EMAIL);
        conta.setNome("Conta de antes");
        conta.setSenhaHash(HASH_DE_ANTES);
        return conta;
    }

    private Usuario gravado() {
        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(usuarioRepository).save(captor.capture());
        return captor.getValue();
    }

    /** O que a classe escreveu no log, como "NÍVEL mensagem": sem a data, a thread e o nome da classe. */
    private static List<String> registros(CapturedOutput saida) {
        return saida.getAll().lines()
                .filter(linha -> linha.contains(INICIO_DO_LOG))
                .map(linha -> {
                    String antesDaMensagem = linha.substring(0, linha.indexOf(INICIO_DO_LOG));
                    String nivel = Stream.of("WARN", "INFO", "ERROR").filter(antesDaMensagem::contains)
                            .findFirst().orElse("?");
                    return nivel + " " + linha.substring(linha.indexOf(INICIO_DO_LOG));
                })
                .toList();
    }

    // ---------- o que foi pedido ----------

    @Test
    @DisplayName("Com as três variáveis e sem conta com esse e-mail, cria a conta de admin")
    void criaQuandoNaoExiste() {
        semContaCom(EMAIL);

        subirCom(EMAIL, NOME, SENHA);

        Usuario gravado = gravado();
        assertEquals(EMAIL, gravado.getEmail());
        assertEquals(NOME, gravado.getNome());
    }

    @Test
    @DisplayName("Já existe o admin com esse e-mail: não cria outro e não troca a senha nem o nome dele")
    void naoDuplicaQuandoJaExiste() {
        Admin existente = contaDeAntes(new Admin());
        jaExiste(existente);

        subirCom(EMAIL, "Outro Nome", "Outra-Senha-123");

        verify(usuarioRepository, never()).save(any());
        assertEquals(HASH_DE_ANTES, existente.getSenhaHash());
        assertEquals("Conta de antes", existente.getNome());
    }

    @ParameterizedTest(name = "as três com o valor [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t"})
    @DisplayName("Sem as três variáveis (vazias ou só com espaços), não consulta o banco, não cria nada e não escreve no log")
    void nadaSemAsVariaveis(String semValor, CapturedOutput saida) {
        subirCom(semValor, semValor, semValor);

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of(), registros(saida));
    }

    // ---------- variáveis pela metade ----------

    @ParameterizedTest(name = "falta {3}")
    @CsvSource(delimiter = '|', textBlock = """
            isabela.admin@kira.test | Isabela Admin | ''              | KIRA_ADMIN_SENHA
            isabela.admin@kira.test | ''            | S3nha-do-Admin! | KIRA_ADMIN_NOME
            ''                      | Isabela Admin | S3nha-do-Admin! | KIRA_ADMIN_EMAIL
            isabela.admin@kira.test | '   '         | ''              | KIRA_ADMIN_NOME, KIRA_ADMIN_SENHA
            ''                      | ''            | S3nha-do-Admin! | KIRA_ADMIN_EMAIL, KIRA_ADMIN_NOME
            ''                      | Isabela Admin | '   '           | KIRA_ADMIN_EMAIL, KIRA_ADMIN_SENHA
            """)
    @DisplayName("Só parte das variáveis: não cria nada e avisa quais faltam, pelo nome e sem nenhum valor")
    void parteDasVariaveis(String email, String nome, String senha, String faltam, CapturedOutput saida) {
        subirCom(email, nome, senha);

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: falta definir " + faltam), registros(saida));
    }

    // ---------- e-mail ----------

    @ParameterizedTest(name = "[{0}]")
    @ValueSource(strings = {"isabela.admin", "isabela.admin@", "@kira.test", "isabela admin@kira.test"})
    @DisplayName("E-mail sem formato de e-mail: não cria nada e avisa qual variável corrigir, sem mostrar o valor")
    void emailInvalido(String email, CapturedOutput saida) {
        subirCom(email, NOME, SENHA);

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: KIRA_ADMIN_EMAIL não é um e-mail válido"),
                registros(saida));
    }

    @Test
    @DisplayName("E-mail é procurado e gravado como no cadastro: sem espaços nas pontas e em minúsculas")
    void emailNormalizado() {
        semContaCom(EMAIL);

        subirCom("  Isabela.Admin@KIRA.Test ", NOME, SENHA);

        assertEquals(EMAIL, gravado().getEmail());
    }

    @Test
    @DisplayName("E-mail maior que a coluna do banco (150): não cria nada e avisa, em vez de falhar na gravação")
    void emailMaiorQueAColuna(CapturedOutput saida) {
        // Válido como e-mail: só o tamanho total passa do limite
        String email = "admin@" + ("a".repeat(60) + ".").repeat(3) + "test";

        subirCom(email, NOME, SENHA);

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: KIRA_ADMIN_EMAIL deve ter no máximo 150 caracteres"),
                registros(saida));
    }

    // ---------- nome ----------

    @Test
    @DisplayName("Nome é gravado sem os espaços das pontas")
    void nomeSemEspacosNasPontas() {
        semContaCom(EMAIL);

        subirCom(EMAIL, "  " + NOME + " ", SENHA);

        assertEquals(NOME, gravado().getNome());
    }

    @Test
    @DisplayName("Nome maior que o do cadastro (150): não cria nada e avisa")
    void nomeMaiorQueOLimite(CapturedOutput saida) {
        subirCom(EMAIL, "a".repeat(151), SENHA);

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: KIRA_ADMIN_NOME deve ter no máximo 150 caracteres"),
                registros(saida));
    }

    // ---------- senha ----------

    @Test
    @DisplayName("Senha com menos de 8 caracteres: não cria nada e avisa, sem mostrar a senha nem o tamanho dela")
    void senhaCurta(CapturedOutput saida) {
        subirCom(EMAIL, NOME, "Abc#123");

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: KIRA_ADMIN_SENHA deve ter no mínimo 8 caracteres"),
                registros(saida));
    }

    @Test
    @DisplayName("Senha acima de 72 bytes, com cada letra acentuada contando 2: não cria nada e avisa, sem mostrar a senha nem o tamanho dela")
    void senhaAcimaDe72Bytes(CapturedOutput saida) {
        // 37 caracteres, abaixo de 72, mas 74 bytes em UTF-8
        String senha = "á".repeat(37);

        subirCom(EMAIL, NOME, senha);

        assertEquals(74, senha.getBytes(StandardCharsets.UTF_8).length);
        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of("WARN Conta de admin não criada: KIRA_ADMIN_SENHA deve ter no máximo 72 caracteres "
                + "(letras com acento contam como 2)"), registros(saida));
    }

    static Stream<String> senhasNoLimite() {
        return Stream.of("Abc#1234", "á".repeat(36));
    }

    @ParameterizedTest(name = "[{0}]")
    @MethodSource("senhasNoLimite")
    @DisplayName("Senha exatamente no limite (8 caracteres; 72 bytes com acento) é aceita e confere com o que foi gravado")
    void senhaNoLimite(String senha) {
        semContaCom(EMAIL);

        subirCom(EMAIL, NOME, senha);

        assertTrue(passwordEncoder.matches(senha, gravado().getSenhaHash()));
    }

    @Test
    @DisplayName("Dois valores errados de uma vez: um aviso para cada variável")
    void doisValoresErrados(CapturedOutput saida) {
        subirCom("isabela.admin", NOME, "Abc#123");

        verifyNoInteractions(usuarioRepository);
        assertEquals(List.of(
                "WARN Conta de admin não criada: KIRA_ADMIN_EMAIL não é um e-mail válido",
                "WARN Conta de admin não criada: KIRA_ADMIN_SENHA deve ter no mínimo 8 caracteres"), registros(saida));
    }

    // ---------- e-mail que já tem conta ----------

    static Stream<Usuario> contasQueNaoSaoDeAdmin() {
        return Stream.of(new Cliente(), new Empresa());
    }

    @ParameterizedTest(name = "{index}")
    @MethodSource("contasQueNaoSaoDeAdmin")
    @DisplayName("E-mail de uma cliente ou de um estúdio: não cria outra conta, não mexe na que existe e avisa com o e-mail mascarado")
    void emailDeContaQueNaoEAdmin(Usuario conta, CapturedOutput saida) {
        Usuario existente = contaDeAntes(conta);
        jaExiste(existente);

        subirCom(EMAIL, NOME, SENHA);

        verify(usuarioRepository, never()).save(any());
        assertEquals(HASH_DE_ANTES, existente.getSenhaHash());
        assertEquals(List.of("WARN Conta de admin não criada: o e-mail " + EMAIL_MASCARADO
                + " já é de uma conta que não é de admin. Use outro e-mail em KIRA_ADMIN_EMAIL"), registros(saida));
    }

    @Test
    @DisplayName("Admin que já existe é o caso normal de toda subida: só uma informação no log, sem aviso")
    void adminQueJaExisteSoInforma(CapturedOutput saida) {
        jaExiste(contaDeAntes(new Admin()));

        subirCom(EMAIL, NOME, SENHA);

        assertEquals(List.of("INFO Conta de admin já existe (" + EMAIL_MASCARADO + "): nada foi alterado"),
                registros(saida));
    }

    // ---------- o que é gravado ----------

    @Test
    @DisplayName("A conta gravada é um Admin ativo, com o papel de admin")
    void gravaAdminAtivo() {
        semContaCom(EMAIL);

        subirCom(EMAIL, NOME, SENHA);

        Usuario gravado = gravado();
        assertInstanceOf(Admin.class, gravado);
        assertEquals(Boolean.TRUE, gravado.getAtivo());
        assertTrue(gravado.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals));
    }

    @Test
    @DisplayName("A senha é gravada só como hash BCrypt, que confere com a senha da variável e com nenhuma outra")
    void senhaGravadaComoHash() {
        semContaCom(EMAIL);

        subirCom(EMAIL, NOME, SENHA);

        String hash = gravado().getSenhaHash();
        assertNotEquals(SENHA, hash);
        assertTrue(hash.startsWith("$2a$10$"), hash);
        assertTrue(passwordEncoder.matches(SENHA, hash));
        assertFalse(passwordEncoder.matches(SENHA + "x", hash));
    }

    // ---------- log ----------

    @Test
    @DisplayName("A criação fica registrada no log com o e-mail mascarado")
    void logDaCriacao(CapturedOutput saida) {
        semContaCom(EMAIL);

        subirCom(EMAIL, NOME, SENHA);

        assertEquals(List.of("INFO Conta de admin criada: " + EMAIL_MASCARADO), registros(saida));
    }

    @Test
    @DisplayName("Banco recusa a gravação (outra instância criou a conta no mesmo instante): a subida continua e só avisa")
    void bancoRecusaAGravacao(CapturedOutput saida) {
        semContaCom(EMAIL);
        when(usuarioRepository.save(any(Usuario.class))).thenThrow(new DataIntegrityViolationException(
                "duplicate key value violates unique constraint: Key (email)=(" + EMAIL + ") already exists"));

        assertDoesNotThrow(() -> subirCom(EMAIL, NOME, SENHA));

        assertEquals(List.of("WARN Conta de admin não criada: o banco recusou a gravação de " + EMAIL_MASCARADO
                + ". Outra instância da API pode ter criado a conta agora mesmo"), registros(saida));
    }

    /** Um jeito de a subida terminar, para conferir o que foi impresso em cada um. */
    private record Caminho(String descricao, String email, String nome, String senha, Usuario existente,
                           boolean bancoRecusa) {
        @Override
        public String toString() {
            return descricao;
        }
    }

    static Stream<Caminho> caminhos() {
        return Stream.of(
                new Caminho("conta criada", EMAIL, NOME, SENHA, null, false),
                new Caminho("admin que já existe", EMAIL, NOME, SENHA, contaDeAntes(new Admin()), false),
                new Caminho("e-mail de outra conta", EMAIL, NOME, SENHA, contaDeAntes(new Cliente()), false),
                new Caminho("banco recusa a gravação", EMAIL, NOME, SENHA, null, true),
                new Caminho("falta o nome", EMAIL, "", SENHA, null, false),
                new Caminho("e-mail inválido", "isabela.admin@", NOME, SENHA, null, false),
                new Caminho("senha curta", EMAIL, NOME, "Abc#123", null, false),
                new Caminho("senha acima de 72 bytes", EMAIL, NOME, "á".repeat(37), null, false));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("caminhos")
    @DisplayName("Em nenhum caminho a senha, o hash dela ou o e-mail inteiro aparecem no que é impresso")
    void nadaSensivelNoQueEImpresso(Caminho caminho, CapturedOutput saida) {
        lenient().when(usuarioRepository.findByEmailIgnoreCase(anyString()))
                .thenReturn(Optional.ofNullable(caminho.existente()));
        if (caminho.bancoRecusa()) {
            when(usuarioRepository.save(any(Usuario.class))).thenThrow(new DataIntegrityViolationException(
                    "duplicate key value violates unique constraint: Key (email)=(" + EMAIL + ") already exists"));
        }

        subirCom(caminho.email(), caminho.nome(), caminho.senha());

        String impresso = saida.getAll();
        assertFalse(impresso.contains(caminho.senha()), impresso);
        assertFalse(impresso.contains("$2a$"), impresso);
        assertFalse(impresso.contains(caminho.email()), impresso);
    }
}
