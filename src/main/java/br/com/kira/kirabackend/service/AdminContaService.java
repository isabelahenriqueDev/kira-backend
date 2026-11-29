package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.entity.Admin;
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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Ações do admin sobre a conta de outra pessoa: bloquear, desbloquear e trocar a senha.
 * Nenhuma vale para conta de administrador nem para conta excluída (LGPD), que não volta a valer.
 * O log de cada ação leva só os ids de quem fez e da conta: é a trilha de quem fez o quê.
 */
@Slf4j
@Service
@RequiredArgsConstructor
// Além da regra de /api/admin no SecurityConfig: o serviço recusa quem não é admin, venha a chamada de onde vier
@PreAuthorize("hasRole('ADMIN')")
public class AdminContaService {

    private final UsuarioRepository usuarioRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final TokenRecuperacaoSenhaRepository tokenRecuperacaoSenhaRepository;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher eventos;

    /** O bloqueio é reversível: corta o acesso da conta e deixa os agendamentos como estão. */
    @Transactional
    public void bloquear(UUID contaId, Usuario admin) {
        Usuario conta = contaQueAceitaAcao(contaId,
                "Não é possível bloquear uma conta de administrador",
                "Conta excluída não pode ser bloqueada");
        if (!conta.isEnabled()) {
            throw new RegraDeNegocioException("Esta conta já está bloqueada");
        }

        // Com ativo = false, o login e o refresh recusam a conta e o filtro do JWT ignora o token que ela já tinha
        conta.setAtivo(false);
        usuarioRepository.save(conta);
        refreshTokenRepository.deleteByUsuarioId(conta.getId());
        // O chat aberto também cai: o ConexoesAoVivo fecha as conexões depois do commit
        eventos.publishEvent(new ContaBloqueadaEvent(conta.getId()));
        registrarNaTrilha("Conta bloqueada pelo admin", admin, conta);
    }

    /** A pessoa volta a entrar com a senha que já tinha. */
    @Transactional
    public void desbloquear(UUID contaId, Usuario admin) {
        // A conta excluída também está desativada: reativá-la devolveria o acesso a uma conta anonimizada
        Usuario conta = contaQueAceitaAcao(contaId,
                "Não é possível desbloquear uma conta de administrador",
                "Conta excluída não pode ser reativada");
        if (conta.isEnabled()) {
            throw new RegraDeNegocioException("Esta conta não está bloqueada");
        }

        conta.setAtivo(true);
        usuarioRepository.save(conta);
        registrarNaTrilha("Conta desbloqueada pelo admin", admin, conta);
    }

    /**
     * Mesmo efeito do RecuperacaoSenhaService.redefinirSenha: a senha antiga para de valer e todas as sessões
     * caem. A conta bloqueada continua bloqueada. A senha nova não vai para log nem para mensagem de erro.
     */
    @Transactional
    public void trocarSenha(UUID contaId, AdminNovaSenhaRequest request, Usuario admin) {
        // O admin troca a própria senha pela rota comum, que confere a senha atual
        Usuario conta = contaQueAceitaAcao(contaId,
                "Não é possível trocar a senha de uma conta de administrador",
                "Conta excluída não pode ter a senha trocada");

        conta.setSenhaHash(passwordEncoder.encode(request.novaSenha()));
        // O JWT emitido antes deste momento deixa de valer,
        // e sem refresh token ninguém consegue um JWT novo sem a senha nova
        conta.setSenhaAlteradaEm(LocalDateTime.now(KiraTimeZone.DEFAULT).truncatedTo(ChronoUnit.SECONDS));
        usuarioRepository.save(conta);
        refreshTokenRepository.deleteByUsuarioId(conta.getId());
        // Um link de recuperação pedido antes não pode servir para trocar a senha de novo
        tokenRecuperacaoSenhaRepository.deleteByUsuarioId(conta.getId());
        // O chat aberto também cai: o ConexoesAoVivo fecha as conexões depois do commit
        eventos.publishEvent(new SenhaRedefinidaEvent(this, conta.getId()));
        registrarNaTrilha("Senha trocada pelo admin", admin, conta);
    }

    /** A conta, já travada para esta transação, desde que não seja de administrador nem tenha sido excluída. */
    private Usuario contaQueAceitaAcao(UUID contaId, String recusaParaAdmin, String recusaParaExcluida) {
        Usuario conta = usuarioRepository.travarParaAcaoDoAdmin(contaId)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Usuário não encontrado"));
        // Cobre também o admin agindo sobre a própria conta
        if (conta instanceof Admin) {
            throw new RegraDeNegocioException(recusaParaAdmin);
        }
        if (conta.foiExcluida()) {
            throw new RegraDeNegocioException(recusaParaExcluida);
        }
        return conta;
    }

    // Grava antes de registrar: se a gravação falhar, a trilha não diz que a ação aconteceu
    private void registrarNaTrilha(String acao, Usuario admin, Usuario conta) {
        usuarioRepository.flush();
        log.info("{}: admin={} conta={}", acao, admin.getId(), conta.getId());
    }
}
