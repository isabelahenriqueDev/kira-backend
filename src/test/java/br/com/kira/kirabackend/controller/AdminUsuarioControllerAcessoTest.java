package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.enums.FiltroVerificacao;
import br.com.kira.kirabackend.domain.enums.SituacaoConta;
import br.com.kira.kirabackend.domain.enums.StatusVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;
import br.com.kira.kirabackend.dto.request.AdminUsuarioFiltro;
import br.com.kira.kirabackend.dto.response.AdminUsuarioDetalheResponse;
import br.com.kira.kirabackend.dto.response.AdminUsuarioResumoResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.AdminUsuarioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminUsuarioController.class)
@Import(SecurityConfig.class)
class AdminUsuarioControllerAcessoTest extends BaseAcessoWeb {

    private static final String BASE = "/api/admin/usuarios";
    private static final AdminUsuarioFiltro SEM_FILTRO = new AdminUsuarioFiltro(null, null, null, null);
    private static final UUID ID = UUID.fromString("7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11");

    @MockBean
    private AdminUsuarioService usuarioService;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    private static PaginaResponse<AdminUsuarioResumoResponse> paginaVazia(int pagina, int tamanho) {
        return new PaginaResponse<>(List.of(), pagina, tamanho, 0, 0);
    }

    // ---------- quem acessa ----------

    @Test
    @DisplayName("Sem token ou com token recusado: 401 na lista e no detalhe")
    void semToken401() throws Exception {
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/" + ID)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).with(tokenInvalido())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE + "/" + ID).with(tokenInvalido())).andExpect(status().isUnauthorized());
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 na lista e no detalhe, sem chegar ao serviço")
    void naoAdmin403() throws Exception {
        for (var usuario : List.of(novaCliente(), novaEmpresa())) {
            mockMvc.perform(get(BASE).with(token(usuario))).andExpect(status().isForbidden());
            mockMvc.perform(get(BASE + "/" + ID).with(token(usuario))).andExpect(status().isForbidden());
            // Nem a própria conta a pessoa vê por aqui
            mockMvc.perform(get(BASE + "/" + usuario.getId()).with(token(usuario))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(usuarioService);
    }

    // ---------- lista ----------

    @Test
    @DisplayName("Admin lista: 200 com o JSON do contrato")
    void adminLista() throws Exception {
        when(usuarioService.listar(SEM_FILTRO, 0, 20)).thenReturn(new PaginaResponse<>(List.of(
                new AdminUsuarioResumoResponse(ID, "Ana Souza", "ana@exemplo.com", TipoUsuario.CLIENTE, true,
                        SituacaoConta.ATIVA, StatusVerificacao.VERIFIED, LocalDateTime.of(2026, 11, 20, 14, 3, 11))),
                0, 20, 1, 1));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "itens": [
                            {
                              "id": "7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11", "nome": "Ana Souza",
                              "email": "ana@exemplo.com", "tipo": "CLIENTE", "ativo": true, "situacao": "ATIVA",
                              "verificacao": "VERIFIED", "dataCriacao": "2026-11-20T14:03:11"
                            }
                          ],
                          "pagina": 0, "tamanho": 20, "totalItens": 1, "totalPaginas": 1
                        }
                        """, true));
    }

    @Test
    @DisplayName("Lista: conta sem verificação sai com o campo verificacao nulo, e não sem o campo")
    void listaComVerificacaoNula() throws Exception {
        when(usuarioService.listar(SEM_FILTRO, 0, 20)).thenReturn(new PaginaResponse<>(List.of(
                new AdminUsuarioResumoResponse(ID, "Conta excluída", "conta-excluida-" + ID, TipoUsuario.EMPRESA, false,
                        SituacaoConta.EXCLUIDA, null, LocalDateTime.of(2026, 11, 2, 9, 0))),
                0, 20, 1, 1));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "itens": [
                            {
                              "id": "7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11", "nome": "Conta excluída",
                              "email": "conta-excluida-7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11", "tipo": "EMPRESA",
                              "ativo": false, "situacao": "EXCLUIDA", "verificacao": null,
                              "dataCriacao": "2026-11-02T09:00:00"
                            }
                          ],
                          "pagina": 0, "tamanho": 20, "totalItens": 1, "totalPaginas": 1
                        }
                        """, true));
    }

    @Test
    @DisplayName("Lista sem parâmetros: página 0, tamanho 20 e nenhum filtro")
    void listaComOsPadroes() throws Exception {
        when(usuarioService.listar(SEM_FILTRO, 0, 20)).thenReturn(paginaVazia(0, 20));

        mockMvc.perform(get(BASE).with(token(novoAdmin()))).andExpect(status().isOk());

        verify(usuarioService).listar(SEM_FILTRO, 0, 20);
    }

    @Test
    @DisplayName("Lista com todos os parâmetros: chegam ao serviço como vieram")
    void listaComTodosOsParametros() throws Exception {
        AdminUsuarioFiltro filtro = new AdminUsuarioFiltro("ana", TipoUsuario.CLIENTE, false,
                FiltroVerificacao.IN_REVIEW);
        when(usuarioService.listar(filtro, 2, 50)).thenReturn(paginaVazia(2, 50));

        mockMvc.perform(get(BASE).param("busca", "ana").param("tipo", "CLIENTE").param("ativo", "false")
                        .param("verificacao", "IN_REVIEW").param("pagina", "2").param("tamanho", "50")
                        .with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagina").value(2))
                .andExpect(jsonPath("$.tamanho").value(50));

        verify(usuarioService).listar(filtro, 2, 50);
    }

    @ParameterizedTest
    @EnumSource(TipoUsuario.class)
    @DisplayName("Lista: aceita os três tipos de conta no filtro")
    void listaPorTipo(TipoUsuario tipo) throws Exception {
        AdminUsuarioFiltro filtro = new AdminUsuarioFiltro(null, tipo, null, null);
        when(usuarioService.listar(filtro, 0, 20)).thenReturn(paginaVazia(0, 20));

        mockMvc.perform(get(BASE).param("tipo", tipo.name()).with(token(novoAdmin()))).andExpect(status().isOk());

        verify(usuarioService).listar(filtro, 0, 20);
    }

    @ParameterizedTest
    @EnumSource(FiltroVerificacao.class)
    @DisplayName("Lista: aceita os quatro status de verificação e o SEM_VERIFICACAO no filtro")
    void listaPorVerificacao(FiltroVerificacao verificacao) throws Exception {
        AdminUsuarioFiltro filtro = new AdminUsuarioFiltro(null, null, null, verificacao);
        when(usuarioService.listar(filtro, 0, 20)).thenReturn(paginaVazia(0, 20));

        mockMvc.perform(get(BASE).param("verificacao", verificacao.name()).with(token(novoAdmin())))
                .andExpect(status().isOk());

        verify(usuarioService).listar(filtro, 0, 20);
    }

    @Test
    @DisplayName("Lista com os parâmetros vazios, como a tela manda sem filtro: nenhum filtro e os padrões da página")
    void listaComParametrosVazios() throws Exception {
        AdminUsuarioFiltro buscaVazia = new AdminUsuarioFiltro("", null, null, null);
        when(usuarioService.listar(buscaVazia, 0, 20)).thenReturn(paginaVazia(0, 20));

        mockMvc.perform(get(BASE).param("busca", "").param("tipo", "").param("ativo", "").param("verificacao", "")
                        .param("pagina", "").param("tamanho", "").with(token(novoAdmin())))
                .andExpect(status().isOk());

        verify(usuarioService).listar(buscaVazia, 0, 20);
    }

    @ParameterizedTest
    @CsvSource({"tipo, GERENTE", "ativo, talvez", "verificacao, APROVADA", "verificacao, SEM", "pagina, abc",
            "pagina, 1.5", "tamanho, dez", "tamanho, 99999999999"})
    @DisplayName("Lista com parâmetro que não existe ou não é número: 400 de requisição inválida")
    void listaComParametroInvalido400(String parametro, String valor) throws Exception {
        mockMvc.perform(get(BASE).param(parametro, valor).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE));
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("Lista com tamanho fora do limite: 400 de regra de negócio, com a mensagem do serviço")
    void listaForaDoLimite400() throws Exception {
        when(usuarioService.listar(SEM_FILTRO, 0, 101))
                .thenThrow(new RegraDeNegocioException("O tamanho da página deve ser de 1 a 100"));

        mockMvc.perform(get(BASE).param("tamanho", "101").with(token(novoAdmin())))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", BASE))
                .andExpect(jsonPath("$.mensagem").value("O tamanho da página deve ser de 1 a 100"));
    }

    // ---------- detalhe ----------

    @Test
    @DisplayName("Admin vê o detalhe: 200 com o JSON do contrato")
    void adminDetalha() throws Exception {
        when(usuarioService.detalhar(ID)).thenReturn(new AdminUsuarioDetalheResponse(ID, "Estúdio Bela",
                "bela@exemplo.com", "62999990000", TipoUsuario.EMPRESA, TipoEstabelecimento.ESTABELECIMENTO, false,
                SituacaoConta.BLOQUEADA, "**.345.678/0001-**", "Goiânia", "GO", StatusVerificacao.IN_REVIEW,
                LocalDateTime.of(2026, 11, 2, 9, 0), new AdminUsuarioDetalheResponse.Totais(14, 3, 9)));

        mockMvc.perform(get(BASE + "/" + ID).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": "7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11", "nome": "Estúdio Bela",
                          "email": "bela@exemplo.com", "telefone": "62999990000",
                          "tipo": "EMPRESA", "tipoEstabelecimento": "ESTABELECIMENTO",
                          "ativo": false, "situacao": "BLOQUEADA",
                          "documento": "**.345.678/0001-**",
                          "cidade": "Goiânia", "estado": "GO",
                          "verificacao": "IN_REVIEW",
                          "dataCriacao": "2026-11-02T09:00:00",
                          "totais": { "agendamentos": 14, "avaliacoesFeitas": 3, "avaliacoesRecebidas": 9 }
                        }
                        """, true));
    }

    @Test
    @DisplayName("Detalhe de admin: os campos que ele não tem saem nulos, e não faltando")
    void detalheComCamposNulos() throws Exception {
        when(usuarioService.detalhar(ID)).thenReturn(new AdminUsuarioDetalheResponse(ID, "Admin", "admin@exemplo.com",
                null, TipoUsuario.ADMIN, null, true, SituacaoConta.ATIVA, null, null, null, null,
                LocalDateTime.of(2026, 11, 2, 9, 0), new AdminUsuarioDetalheResponse.Totais(0, 0, 0)));

        mockMvc.perform(get(BASE + "/" + ID).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "id": "7d2f0c0e-5d0b-4d55-9a53-1f6f3b1f0a11", "nome": "Admin",
                          "email": "admin@exemplo.com", "telefone": null,
                          "tipo": "ADMIN", "tipoEstabelecimento": null,
                          "ativo": true, "situacao": "ATIVA",
                          "documento": null,
                          "cidade": null, "estado": null,
                          "verificacao": null,
                          "dataCriacao": "2026-11-02T09:00:00",
                          "totais": { "agendamentos": 0, "avaliacoesFeitas": 0, "avaliacoesRecebidas": 0 }
                        }
                        """, true));
    }

    @Test
    @DisplayName("Detalhe com id que não é UUID: 400 de requisição inválida")
    void detalheComIdInvalido400() throws Exception {
        mockMvc.perform(get(BASE + "/123").with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/123"));
        mockMvc.perform(get(BASE + "/nao-e-uuid").with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE + "/nao-e-uuid"));
        verifyNoInteractions(usuarioService);
    }

    @Test
    @DisplayName("Detalhe de conta que não existe: 404 com \"Usuário não encontrado\"")
    void detalheInexistente404() throws Exception {
        when(usuarioService.detalhar(ID)).thenThrow(new RecursoNaoEncontradoException("Usuário não encontrado"));

        mockMvc.perform(get(BASE + "/" + ID).with(token(novoAdmin())))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", BASE + "/" + ID))
                .andExpect(jsonPath("$.mensagem").value("Usuário não encontrado"));
    }
}
