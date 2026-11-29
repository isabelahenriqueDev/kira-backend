package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.entity.Cliente;
import br.com.kira.kirabackend.domain.entity.Empresa;
import br.com.kira.kirabackend.domain.entity.Usuario;
import br.com.kira.kirabackend.dto.request.AdminNovaSenhaRequest;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.observer.ContaBloqueadaEvent;
import br.com.kira.kirabackend.observer.SenhaRedefinidaEvent;
import br.com.kira.kirabackend.repository.RefreshTokenRepository;
import br.com.kira.kirabackend.repository.TokenRecuperacaoSenhaRepository;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.util.KiraTimeZone;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.function.Executable;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@DisplayName("Ações do admin sobre uma conta")
class AdminContaServiceTest {

    private static final String HASH_ANTIGO = "$2a$10$hash-antigo";
    private static final String HASH_NOVO = "$2a$10$hash-novo";
    private static final String SENHA_NOVA = "SenhaQueOAdminDefiniu1";
    private static final AdminNovaSenhaRequest PEDIDO = new AdminNovaSenhaRequest(SENHA_NOVA);

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    @Mock
    private TokenRecuperacaoSenhaRepository tokenRecuperacaoSenhaRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private ApplicationEventPublisher eventos;

    @InjectMocks
    private AdminContaService service;

    private Admin admin;
    private Cliente cliente;

    @BeforeEach
    void setUp() {
        admin = conta(new Admin(), "Raquel Admin", "raquel.admin@kira.test");
        cliente = conta(new Cliente(), "Ana Souza", "ana.souza@kira.test");
    }

    private static <T extends Usuario> T conta(T conta, String nome, String email) {
        conta.setId(UUID.randomUUID());
        conta.setNome(nome);
        conta.setEmail(email);
        conta.setSenhaHash(HASH_ANTIGO);
        conta.setAtivo(true);
        return conta;
    }

    /** Como a conta fica depois da exclusão pela própria pessoa (ExclusaoContaService). */
    private static Cliente contaExcluida() {
        Cliente excluida = conta(new Cliente(), ExclusaoContaService.NOME_CONTA_EXCLUIDA, null);
        // Sem "@": é por este e-mail que a conta excluída é reconhecida
        excluida.setEmail(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + excluida.getId());
        excluida.setAtivo(false);
        return excluida;
    }

    private <T extends Usuario> T encontrada(T conta) {
        when(usuarioRepository.travarParaAcaoDoAdmin(conta.getId())).thenReturn(Optional.of(conta));
        return conta;
    }

    private static String recusa(Executable acao) {
        return assertThrows(RegraDeNegocioException.class, acao).getMessage();
    }

    /** A regra recusou: nada foi gravado, apagado nem publicado, e a conta ficou como estava. */
    private void assertNadaMudou(Usuario conta, boolean ativoAntes) {
        assertEquals(ativoAntes, conta.getAtivo());
        assertEquals(HASH_ANTIGO, conta.getSenhaHash());
        assertNull(conta.getSenhaAlteradaEm());
        verify(usuarioRepository, never()).save(any());
        verifyNoInteractions(refreshTokenRepository, tokenRecuperacaoSenhaRepository, passwordEncoder, eventos);
    }

    /** A trilha tem os dois ids e nenhum dado pessoal da conta ou do admin. */
    private void assertTrilha(CapturedOutput saida, String acao, Usuario conta) {
        String log = saida.getOut();
        assertTrue(log.contains(acao + ": admin=" + admin.getId() + " conta=" + conta.getId()), log);
        assertFalse(log.contains(conta.getEmail()), log);
        assertFalse(log.contains(conta.getNome()), log);
        assertFalse(log.contains(admin.getEmail()), log);
        assertFalse(log.contains(admin.getNome()), log);
    }

    // ---------- bloquear ----------

    @Nested
    @DisplayName("bloquear")
    class Bloquear {

        @Test
        @DisplayName("Bloquear grava a conta desativada")
        void desativa() {
            encontrada(cliente);

            service.bloquear(cliente.getId(), admin);

            assertFalse(cliente.getAtivo());
            verify(usuarioRepository).save(cliente);
        }

        @Test
        @DisplayName("Bloquear apaga os refresh tokens da conta: a sessão dela não renova mais")
        void apagaRefreshTokens() {
            encontrada(cliente);

            service.bloquear(cliente.getId(), admin);

            verify(refreshTokenRepository).deleteByUsuarioId(cliente.getId());
        }

        @Test
        @DisplayName("Bloquear publica o evento que fecha o chat aberto da conta")
        void publicaEvento() {
            encontrada(cliente);

            service.bloquear(cliente.getId(), admin);

            // O ConexoesAoVivo escuta este evento depois do commit
            verify(eventos).publishEvent(new ContaBloqueadaEvent(cliente.getId()));
        }

        @Test
        @DisplayName("Bloquear não troca a senha nem apaga os links de recuperação: o bloqueio é reversível")
        void naoMexeNaSenha() {
            encontrada(cliente);

            service.bloquear(cliente.getId(), admin);

            assertEquals(HASH_ANTIGO, cliente.getSenhaHash());
            assertNull(cliente.getSenhaAlteradaEm());
            verifyNoInteractions(passwordEncoder, tokenRecuperacaoSenhaRepository);
        }

        @Test
        @DisplayName("Estúdio também é bloqueado")
        void bloqueiaEstudio() {
            Empresa estudio = encontrada(conta(new Empresa(), "Estúdio Bela", "bela@kira.test"));

            service.bloquear(estudio.getId(), admin);

            assertFalse(estudio.getAtivo());
            verify(usuarioRepository).save(estudio);
        }

        @Test
        @DisplayName("O log do bloqueio leva os ids do admin e da conta, sem nome nem e-mail")
        void registraNoLog(CapturedOutput saida) {
            encontrada(cliente);

            service.bloquear(cliente.getId(), admin);

            assertTrilha(saida, "Conta bloqueada pelo admin", cliente);
        }

        @Test
        @DisplayName("Se o bloqueio não chega a ser gravado, o log não diz que a conta foi bloqueada")
        void semGravarNaoRegistra(CapturedOutput saida) {
            encontrada(cliente);
            doThrow(new IllegalStateException("banco fora do ar")).when(usuarioRepository).flush();
            UUID id = cliente.getId();

            assertThrows(IllegalStateException.class, () -> service.bloquear(id, admin));

            assertFalse(saida.getOut().contains("Conta bloqueada pelo admin"), saida.getOut());
        }

        @Test
        @DisplayName("Bloquear outro administrador é recusado e nada muda")
        void outroAdmin() {
            Admin outro = encontrada(conta(new Admin(), "Outro Admin", "outro.admin@kira.test"));
            UUID id = outro.getId();

            String mensagem = recusa(() -> service.bloquear(id, admin));

            assertEquals("Não é possível bloquear uma conta de administrador", mensagem);
            assertNadaMudou(outro, true);
        }

        @Test
        @DisplayName("O admin não bloqueia a própria conta")
        void proprioAdmin() {
            encontrada(admin);
            UUID id = admin.getId();

            String mensagem = recusa(() -> service.bloquear(id, admin));

            assertEquals("Não é possível bloquear uma conta de administrador", mensagem);
            assertNadaMudou(admin, true);
        }

        @Test
        @DisplayName("Conta excluída não é bloqueada: a recusa não a confunde com conta já bloqueada")
        void contaExcluidaRecusada() {
            Cliente excluida = encontrada(contaExcluida());
            UUID id = excluida.getId();

            String mensagem = recusa(() -> service.bloquear(id, admin));

            assertEquals("Conta excluída não pode ser bloqueada", mensagem);
            assertNadaMudou(excluida, false);
        }

        @Test
        @DisplayName("Bloquear quem já está bloqueada é recusado, sem apagar nem publicar nada de novo")
        void jaBloqueada() {
            cliente.setAtivo(false);
            encontrada(cliente);
            UUID id = cliente.getId();

            String mensagem = recusa(() -> service.bloquear(id, admin));

            assertEquals("Esta conta já está bloqueada", mensagem);
            assertNadaMudou(cliente, false);
        }

        @Test
        @DisplayName("Conta inexistente: 404 e nada é gravado")
        void inexistente() {
            UUID id = UUID.randomUUID();
            when(usuarioRepository.travarParaAcaoDoAdmin(id)).thenReturn(Optional.empty());

            RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                    () -> service.bloquear(id, admin));

            assertEquals("Usuário não encontrado", erro.getMessage());
            verify(usuarioRepository, never()).save(any());
            verifyNoInteractions(refreshTokenRepository, eventos);
        }
    }

    // ---------- desbloquear ----------

    @Nested
    @DisplayName("desbloquear")
    class Desbloquear {

        @BeforeEach
        void contaBloqueada() {
            cliente.setAtivo(false);
        }

        @Test
        @DisplayName("Desbloquear grava a conta ativa de novo")
        void reativa() {
            encontrada(cliente);

            service.desbloquear(cliente.getId(), admin);

            assertTrue(cliente.getAtivo());
            verify(usuarioRepository).save(cliente);
        }

        @Test
        @DisplayName("Desbloquear mantém a senha que a conta já tinha e não apaga nem publica nada")
        void mantemASenha() {
            encontrada(cliente);

            service.desbloquear(cliente.getId(), admin);

            assertEquals(HASH_ANTIGO, cliente.getSenhaHash());
            assertNull(cliente.getSenhaAlteradaEm());
            verifyNoInteractions(passwordEncoder, refreshTokenRepository, tokenRecuperacaoSenhaRepository, eventos);
        }

        @Test
        @DisplayName("O log do desbloqueio leva os ids do admin e da conta, sem nome nem e-mail")
        void registraNoLog(CapturedOutput saida) {
            encontrada(cliente);

            service.desbloquear(cliente.getId(), admin);

            assertTrilha(saida, "Conta desbloqueada pelo admin", cliente);
        }

        @Test
        @DisplayName("Se o desbloqueio não chega a ser gravado, o log não diz que a conta foi desbloqueada")
        void semGravarNaoRegistra(CapturedOutput saida) {
            encontrada(cliente);
            doThrow(new IllegalStateException("banco fora do ar")).when(usuarioRepository).flush();
            UUID id = cliente.getId();

            assertThrows(IllegalStateException.class, () -> service.desbloquear(id, admin));

            assertFalse(saida.getOut().contains("Conta desbloqueada pelo admin"), saida.getOut());
        }

        @Test
        @DisplayName("Conta excluída não é reativada: continua desativada e anonimizada")
        void contaExcluidaNaoVolta() {
            Cliente excluida = encontrada(contaExcluida());
            String emailAnonimo = excluida.getEmail();
            UUID id = excluida.getId();

            String mensagem = recusa(() -> service.desbloquear(id, admin));

            assertEquals("Conta excluída não pode ser reativada", mensagem);
            assertEquals(emailAnonimo, excluida.getEmail());
            assertTrue(excluida.foiExcluida());
            assertNadaMudou(excluida, false);
        }

        @Test
        @DisplayName("Desbloquear conta de administrador é recusado, mesmo desativada")
        void contaDeAdmin() {
            Admin outro = conta(new Admin(), "Outro Admin", "outro.admin@kira.test");
            outro.setAtivo(false);
            encontrada(outro);
            UUID id = outro.getId();

            String mensagem = recusa(() -> service.desbloquear(id, admin));

            assertEquals("Não é possível desbloquear uma conta de administrador", mensagem);
            assertNadaMudou(outro, false);
        }

        @Test
        @DisplayName("Desbloquear quem não está bloqueada é recusado e nada muda")
        void naoEstaBloqueada() {
            cliente.setAtivo(true);
            encontrada(cliente);
            UUID id = cliente.getId();

            String mensagem = recusa(() -> service.desbloquear(id, admin));

            assertEquals("Esta conta não está bloqueada", mensagem);
            assertNadaMudou(cliente, true);
        }

        @Test
        @DisplayName("Conta inexistente: 404 e nada é gravado")
        void inexistente() {
            UUID id = UUID.randomUUID();
            when(usuarioRepository.travarParaAcaoDoAdmin(id)).thenReturn(Optional.empty());

            RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                    () -> service.desbloquear(id, admin));

            assertEquals("Usuário não encontrado", erro.getMessage());
            verify(usuarioRepository, never()).save(any());
        }
    }

    // ---------- trocar a senha ----------

    @Nested
    @DisplayName("trocarSenha")
    class TrocarSenha {

        private void trocarSenhaDaCliente() {
            encontrada(cliente);
            when(passwordEncoder.encode(SENHA_NOVA)).thenReturn(HASH_NOVO);

            service.trocarSenha(cliente.getId(), PEDIDO, admin);
        }

        @Test
        @DisplayName("Trocar a senha grava o hash do BCrypt, nunca a senha")
        void gravaOHash() {
            trocarSenhaDaCliente();

            assertEquals(HASH_NOVO, cliente.getSenhaHash());
            verify(usuarioRepository).save(cliente);
        }

        @Test
        @DisplayName("Trocar a senha marca quando ela mudou, em segundos inteiros: o token de antes deixa de valer")
        void marcaQuandoMudou() {
            LocalDateTime antes = LocalDateTime.now(KiraTimeZone.DEFAULT).truncatedTo(ChronoUnit.SECONDS);

            trocarSenhaDaCliente();

            LocalDateTime alteradaEm = cliente.getSenhaAlteradaEm();
            assertNotNull(alteradaEm);
            // Em segundos inteiros, como o "iat" do JWT
            assertEquals(0, alteradaEm.getNano());
            assertFalse(alteradaEm.isBefore(antes));
            assertFalse(alteradaEm.isAfter(LocalDateTime.now(KiraTimeZone.DEFAULT)));
        }

        @Test
        @DisplayName("Trocar a senha apaga os refresh tokens da conta: nenhuma sessão antiga renova")
        void apagaRefreshTokens() {
            trocarSenhaDaCliente();

            verify(refreshTokenRepository).deleteByUsuarioId(cliente.getId());
        }

        @Test
        @DisplayName("Trocar a senha apaga os links de recuperação pendentes da conta")
        void apagaLinksDeRecuperacao() {
            trocarSenhaDaCliente();

            verify(tokenRecuperacaoSenhaRepository).deleteByUsuarioId(cliente.getId());
        }

        @Test
        @DisplayName("Trocar a senha publica o evento que fecha o chat aberto da conta")
        void publicaEvento() {
            trocarSenhaDaCliente();

            ArgumentCaptor<SenhaRedefinidaEvent> evento = ArgumentCaptor.forClass(SenhaRedefinidaEvent.class);
            verify(eventos).publishEvent(evento.capture());
            assertEquals(cliente.getId(), evento.getValue().getUsuarioId());
        }

        @Test
        @DisplayName("Trocar a senha de conta bloqueada não a desbloqueia")
        void bloqueadaContinuaBloqueada() {
            cliente.setAtivo(false);

            trocarSenhaDaCliente();

            assertEquals(HASH_NOVO, cliente.getSenhaHash());
            assertFalse(cliente.getAtivo());
        }

        @Test
        @DisplayName("O log da troca leva os ids do admin e da conta, sem nome, e-mail, senha nem hash")
        void registraNoLog(CapturedOutput saida) {
            trocarSenhaDaCliente();

            assertTrilha(saida, "Senha trocada pelo admin", cliente);
            assertFalse(saida.getAll().contains(SENHA_NOVA), saida.getAll());
            assertFalse(saida.getAll().contains(HASH_NOVO), saida.getAll());
        }

        @Test
        @DisplayName("Se a troca não chega a ser gravada, o log não diz que a senha foi trocada")
        void semGravarNaoRegistra(CapturedOutput saida) {
            encontrada(cliente);
            when(passwordEncoder.encode(SENHA_NOVA)).thenReturn(HASH_NOVO);
            doThrow(new IllegalStateException("banco fora do ar")).when(usuarioRepository).flush();
            UUID id = cliente.getId();

            assertThrows(IllegalStateException.class, () -> service.trocarSenha(id, PEDIDO, admin));

            assertFalse(saida.getOut().contains("Senha trocada pelo admin"), saida.getOut());
        }

        @Test
        @DisplayName("Trocar a senha de outro administrador é recusado e nada muda")
        void outroAdmin() {
            Admin outro = encontrada(conta(new Admin(), "Outro Admin", "outro.admin@kira.test"));
            UUID id = outro.getId();

            String mensagem = recusa(() -> service.trocarSenha(id, PEDIDO, admin));

            assertEquals("Não é possível trocar a senha de uma conta de administrador", mensagem);
            assertNadaMudou(outro, true);
        }

        @Test
        @DisplayName("O admin não troca a própria senha por aqui: a rota comum confere a senha atual")
        void proprioAdmin() {
            encontrada(admin);
            UUID id = admin.getId();

            String mensagem = recusa(() -> service.trocarSenha(id, PEDIDO, admin));

            assertEquals("Não é possível trocar a senha de uma conta de administrador", mensagem);
            assertNadaMudou(admin, true);
        }

        @Test
        @DisplayName("Conta excluída não recebe senha nova e continua desativada")
        void contaExcluidaRecusada() {
            Cliente excluida = encontrada(contaExcluida());
            UUID id = excluida.getId();

            String mensagem = recusa(() -> service.trocarSenha(id, PEDIDO, admin));

            assertEquals("Conta excluída não pode ter a senha trocada", mensagem);
            assertNadaMudou(excluida, false);
        }

        @Test
        @DisplayName("Conta inexistente: 404 e a senha nem chega ao BCrypt")
        void inexistente() {
            UUID id = UUID.randomUUID();
            when(usuarioRepository.travarParaAcaoDoAdmin(id)).thenReturn(Optional.empty());

            RecursoNaoEncontradoException erro = assertThrows(RecursoNaoEncontradoException.class,
                    () -> service.trocarSenha(id, PEDIDO, admin));

            assertEquals("Usuário não encontrado", erro.getMessage());
            verify(usuarioRepository, never()).save(any());
            verifyNoInteractions(passwordEncoder, refreshTokenRepository, tokenRecuperacaoSenhaRepository, eventos);
        }
    }
}
