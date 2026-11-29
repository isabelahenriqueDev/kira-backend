package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.dto.request.AdminUsuarioFiltro;
import br.com.kira.kirabackend.repository.AdminIndicadoresRepository;
import br.com.kira.kirabackend.repository.AdminUsuarioRepository;
import br.com.kira.kirabackend.repository.UsuarioRepository;
import br.com.kira.kirabackend.repository.VerificacaoIdentidadeRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * O @PreAuthorize das consultas do admin, com a segurança de método ligada como no SecurityConfig e sem
 * passar por rota nenhuma: se um dia uma rota fora de /api/admin chamar estes services, eles se protegem sozinhos.
 */
@SpringJUnitConfig(AdminConsultasSoParaAdminTest.Configuracao.class)
class AdminConsultasSoParaAdminTest {

    private static final AdminUsuarioFiltro SEM_FILTRO = new AdminUsuarioFiltro(null, null, null, null);

    @Configuration
    @EnableMethodSecurity
    @Import({AdminIndicadoresService.class, AdminUsuarioService.class})
    static class Configuracao {
    }

    @Autowired
    private AdminIndicadoresService indicadoresService;

    @Autowired
    private AdminUsuarioService usuarioService;

    @MockBean
    private AdminIndicadoresRepository indicadoresRepository;

    @MockBean
    private AdminUsuarioRepository consultaRepository;

    @MockBean
    private UsuarioRepository usuarioRepository;

    @MockBean
    private VerificacaoIdentidadeRepository verificacaoRepository;

    private void assertTudoRecusado(Class<? extends RuntimeException> recusa) {
        UUID id = UUID.randomUUID();

        assertThrows(recusa, () -> indicadoresService.gerar(null, null));
        assertThrows(recusa, () -> usuarioService.listar(SEM_FILTRO, 0, 20));
        assertThrows(recusa, () -> usuarioService.detalhar(id));
        verifyNoInteractions(indicadoresRepository, consultaRepository, usuarioRepository, verificacaoRepository);
    }

    @Test
    @WithMockUser(roles = "USER")
    @DisplayName("Cliente é recusada nas três consultas, antes de qualquer acesso ao banco")
    void clienteRecusada() {
        assertTudoRecusado(AccessDeniedException.class);
    }

    @Test
    @WithMockUser(roles = {"EMPRESA", "USER"})
    @DisplayName("Empresa é recusada nas três consultas, antes de qualquer acesso ao banco")
    void empresaRecusada() {
        assertTudoRecusado(AccessDeniedException.class);
    }

    @Test
    @DisplayName("Sem ninguém logado, as três consultas são recusadas")
    void semLoginRecusado() {
        assertTudoRecusado(AuthenticationCredentialsNotFoundException.class);
    }

    @Test
    @WithMockUser(roles = {"ADMIN", "USER"})
    @DisplayName("Admin passa pelo @PreAuthorize e chega às consultas")
    void adminPassa() {
        when(indicadoresRepository.totais(null, null)).thenReturn(new AdminIndicadoresRepository.Totais(0, 0, 0, 0));

        assertDoesNotThrow(() -> indicadoresService.gerar(null, null));
        assertDoesNotThrow(() -> usuarioService.listar(SEM_FILTRO, 0, 20));
    }
}
