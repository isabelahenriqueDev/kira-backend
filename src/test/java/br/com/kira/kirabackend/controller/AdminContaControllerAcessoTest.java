package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.dto.request.AdminNovaSenhaRequest;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.AdminContaService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminContaController.class)
@Import(SecurityConfig.class)
class AdminContaControllerAcessoTest extends BaseAcessoWeb {

    private static final String BASE = "/api/admin/usuarios";
    private static final String SENHA_NOVA = "SenhaQueOAdminDefiniu1";

    @MockBean
    private AdminContaService contaService;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    private static MockHttpServletRequestBuilder bloquear(Object id) {
        return patch(BASE + "/" + id + "/bloquear");
    }

    private static MockHttpServletRequestBuilder desbloquear(Object id) {
        return patch(BASE + "/" + id + "/desbloquear");
    }

    private static MockHttpServletRequestBuilder senha(Object id, String corpo) {
        MockHttpServletRequestBuilder pedido = patch(BASE + "/" + id + "/senha");
        return corpo == null ? pedido : pedido.contentType(MediaType.APPLICATION_JSON).content(corpo);
    }

    private static String corpoComSenha(String senha) {
        return "{\"novaSenha\":\"" + senha + "\"}";
    }

    // ---------- quem acessa ----------

    @Test
    @DisplayName("Sem token: 401 nas três rotas")
    void semToken401() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(bloquear(id)).andExpect(status().isUnauthorized());
        mockMvc.perform(desbloquear(id)).andExpect(status().isUnauthorized());
        mockMvc.perform(senha(id, corpoComSenha(SENHA_NOVA))).andExpect(status().isUnauthorized());

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Token vencido ou adulterado: 401 nas três rotas")
    void tokenInvalido401() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(bloquear(id).with(tokenInvalido())).andExpect(status().isUnauthorized());
        mockMvc.perform(desbloquear(id).with(tokenInvalido())).andExpect(status().isUnauthorized());
        mockMvc.perform(senha(id, corpoComSenha(SENHA_NOVA)).with(tokenInvalido()))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 nas três rotas, sem chegar ao serviço")
    void naoAdmin403() throws Exception {
        UUID id = UUID.randomUUID();

        for (var usuario : List.of(novaCliente(), novaEmpresa())) {
            mockMvc.perform(bloquear(id).with(token(usuario))).andExpect(status().isForbidden());
            mockMvc.perform(desbloquear(id).with(token(usuario))).andExpect(status().isForbidden());
            mockMvc.perform(senha(id, corpoComSenha(SENHA_NOVA)).with(token(usuario)))
                    .andExpect(status().isForbidden());
        }

        verifyNoInteractions(contaService);
    }

    // ---------- admin ----------

    @Test
    @DisplayName("Admin bloqueia: 204 sem corpo, com o admin logado como autor")
    void adminBloqueia() throws Exception {
        Admin admin = novoAdmin();
        UUID id = UUID.randomUUID();

        mockMvc.perform(bloquear(id).with(token(admin)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(contaService).bloquear(id, admin);
    }

    @Test
    @DisplayName("Admin desbloqueia: 204 sem corpo, com o admin logado como autor")
    void adminDesbloqueia() throws Exception {
        Admin admin = novoAdmin();
        UUID id = UUID.randomUUID();

        mockMvc.perform(desbloquear(id).with(token(admin)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(contaService).desbloquear(id, admin);
    }

    @Test
    @DisplayName("Admin troca a senha: 204 sem corpo, e a senha enviada chega ao serviço")
    void adminTrocaSenha() throws Exception {
        Admin admin = novoAdmin();
        UUID id = UUID.randomUUID();

        mockMvc.perform(senha(id, corpoComSenha(SENHA_NOVA)).with(token(admin)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(contaService).trocarSenha(id, new AdminNovaSenhaRequest(SENHA_NOVA), admin);
    }

    // ---------- corpo da senha ----------

    static Stream<Arguments> senhasInvalidas() {
        return Stream.of(
                Arguments.of("vazia", ""),
                Arguments.of("só espaços", " ".repeat(10)),
                Arguments.of("curta (7 caracteres)", "Senha12"),
                Arguments.of("acima de 72 bytes", "a".repeat(73)),
                Arguments.of("acima de 72 bytes contando o acento", "ã".repeat(37)));
    }

    @ParameterizedTest(name = "senha {0}")
    @MethodSource("senhasInvalidas")
    @DisplayName("Senha fora da regra do cadastro: 400 de validação, apontando o campo, sem chegar ao serviço")
    void senhaInvalida400(String caso, String senhaInvalida) throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(senha(id, corpoComSenha(senhaInvalida)).with(token(novoAdmin())))
                .andExpect(erro(400, "VALIDACAO", BASE + "/" + id + "/senha"))
                .andExpect(jsonPath("$.erros.novaSenha").isNotEmpty());

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Corpo sem o campo da senha: 400 de validação")
    void semOCampo400() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(senha(id, "{}").with(token(novoAdmin())))
                .andExpect(erro(400, "VALIDACAO", BASE + "/" + id + "/senha"))
                .andExpect(jsonPath("$.erros.novaSenha").value("Nova senha é obrigatória"));

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Troca de senha sem corpo: 400")
    void semCorpo400() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(senha(id, null).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/" + id + "/senha"));

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Corpo que não é JSON: 400")
    void corpoQuebrado400() throws Exception {
        UUID id = UUID.randomUUID();

        mockMvc.perform(senha(id, "{\"novaSenha\":").with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/" + id + "/senha"));

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("A senha recusada na validação não volta na resposta")
    void senhaRecusadaNaoVoltaNaResposta() throws Exception {
        String longaDemais = "SenhaQueNaoPodeVoltar-" + "x".repeat(60);

        mockMvc.perform(senha(UUID.randomUUID(), corpoComSenha(longaDemais)).with(token(novoAdmin())))
                .andExpect(status().isBadRequest())
                .andExpect(content().string(not(containsString("SenhaQueNaoPodeVoltar"))));
    }

    // ---------- id e conta ----------

    @Test
    @DisplayName("Id que não é UUID: 400 nas três rotas, sem chegar ao serviço")
    void idInvalido400() throws Exception {
        Admin admin = novoAdmin();

        mockMvc.perform(bloquear("abc").with(token(admin)))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/abc/bloquear"));
        mockMvc.perform(desbloquear("abc").with(token(admin)))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/abc/desbloquear"));
        mockMvc.perform(senha("abc", corpoComSenha(SENHA_NOVA)).with(token(admin)))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/abc/senha"));

        verifyNoInteractions(contaService);
    }

    @Test
    @DisplayName("Conta inexistente: 404 nas três rotas")
    void contaInexistente404() throws Exception {
        Admin admin = novoAdmin();
        UUID id = UUID.randomUUID();
        var naoEncontrada = new RecursoNaoEncontradoException("Usuário não encontrado");
        doThrow(naoEncontrada).when(contaService).bloquear(id, admin);
        doThrow(naoEncontrada).when(contaService).desbloquear(id, admin);
        doThrow(naoEncontrada).when(contaService).trocarSenha(id, new AdminNovaSenhaRequest(SENHA_NOVA), admin);

        mockMvc.perform(bloquear(id).with(token(admin)))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", BASE + "/" + id + "/bloquear"));
        mockMvc.perform(desbloquear(id).with(token(admin)))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", BASE + "/" + id + "/desbloquear"));
        mockMvc.perform(senha(id, corpoComSenha(SENHA_NOVA)).with(token(admin)))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", BASE + "/" + id + "/senha"))
                .andExpect(jsonPath("$.mensagem").value("Usuário não encontrado"));
    }

    @Test
    @DisplayName("Ação recusada pela regra: 400 com a mensagem do serviço")
    void regraRecusada400() throws Exception {
        Admin admin = novoAdmin();
        UUID id = UUID.randomUUID();
        doThrow(new RegraDeNegocioException("Não é possível bloquear uma conta de administrador"))
                .when(contaService).bloquear(id, admin);
        doThrow(new RegraDeNegocioException("Conta excluída não pode ser reativada"))
                .when(contaService).desbloquear(id, admin);

        mockMvc.perform(bloquear(id).with(token(admin)))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", BASE + "/" + id + "/bloquear"))
                .andExpect(jsonPath("$.mensagem").value("Não é possível bloquear uma conta de administrador"));
        mockMvc.perform(desbloquear(id).with(token(admin)))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", BASE + "/" + id + "/desbloquear"))
                .andExpect(jsonPath("$.mensagem").value("Conta excluída não pode ser reativada"));
    }
}
