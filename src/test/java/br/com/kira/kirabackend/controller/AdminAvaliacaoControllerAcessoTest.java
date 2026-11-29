package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.enums.TipoAvaliador;
import br.com.kira.kirabackend.dto.response.AdminAvaliacaoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.AdminAvaliacaoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminAvaliacaoController.class)
@Import(SecurityConfig.class)
class AdminAvaliacaoControllerAcessoTest extends BaseAcessoWeb {

    private static final String BASE = "/api/admin/avaliacoes";
    private static final UUID AVALIACAO = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CLIENTE = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ESTUDIO = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID AGENDAMENTO = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final PaginaResponse<AdminAvaliacaoResponse> VAZIA = new PaginaResponse<>(List.of(), 0, 20, 0, 0);

    @MockBean
    private AdminAvaliacaoService service;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    private static PaginaResponse<AdminAvaliacaoResponse> pagina(String comentario) {
        return new PaginaResponse<>(List.of(new AdminAvaliacaoResponse(
                AVALIACAO, 2, comentario, TipoAvaliador.CLIENTE,
                new AdminContaRefResponse(CLIENTE, "Ana Souza"), new AdminContaRefResponse(ESTUDIO, "Estúdio Bela"),
                AGENDAMENTO, LocalDateTime.of(2026, 11, 28, 18, 0))), 0, 20, 1, 1);
    }

    @Test
    @DisplayName("Sem token ou com token recusado: 401")
    void semToken401() throws Exception {
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).with(tokenInvalido())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 sem chegar ao serviço")
    void naoAdmin403() throws Exception {
        for (var usuario : List.of(novaCliente(), novaEmpresa())) {
            mockMvc.perform(get(BASE).with(token(usuario))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Admin lista sem filtros: página 0 de 20, e o JSON é exatamente o do contrato")
    void adminLista() throws Exception {
        when(service.listar(null, null, null, null, null, 0, 20)).thenReturn(pagina("Atrasou meia hora"));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                // Comparação estrita: um campo a mais ou a menos reprova
                .andExpect(content().json("""
                        {
                          "itens": [
                            {
                              "id": "11111111-1111-1111-1111-111111111111", "nota": 2,
                              "comentario": "Atrasou meia hora", "tipoAvaliador": "CLIENTE",
                              "cliente": { "id": "22222222-2222-2222-2222-222222222222", "nome": "Ana Souza" },
                              "estudio": { "id": "33333333-3333-3333-3333-333333333333", "nome": "Estúdio Bela" },
                              "agendamentoId": "44444444-4444-4444-4444-444444444444",
                              "dataCriacao": "2026-11-28T18:00:00"
                            }
                          ],
                          "pagina": 0, "tamanho": 20, "totalItens": 1, "totalPaginas": 1
                        }
                        """, true));
    }

    @Test
    @DisplayName("Avaliação sem comentário: o campo vem no JSON com valor nulo")
    void semComentario() throws Exception {
        when(service.listar(null, null, null, null, null, 0, 20)).thenReturn(pagina(null));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens[0].comentario").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].nota").value(2));
    }

    @Test
    @DisplayName("Admin lista com filtros: quem avaliou, nota, período, conta e página chegam ao serviço já convertidos")
    void adminListaComFiltros() throws Exception {
        when(service.listar(TipoAvaliador.EMPRESA, 4, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                ESTUDIO, 1, 5)).thenReturn(new PaginaResponse<>(List.of(), 1, 5, 0, 0));

        mockMvc.perform(get(BASE).with(token(novoAdmin()))
                        .param("tipoAvaliador", "EMPRESA")
                        .param("nota", "4")
                        .param("dataInicio", "2026-11-01")
                        .param("dataFim", "2026-11-30")
                        .param("usuarioId", ESTUDIO.toString())
                        .param("pagina", "1")
                        .param("tamanho", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens").isEmpty())
                .andExpect(jsonPath("$.pagina").value(1))
                .andExpect(jsonPath("$.tamanho").value(5));
    }

    @Test
    @DisplayName("Filtros enviados em branco (tipoAvaliador=&nota=...) valem como não informados")
    void filtrosEmBranco() throws Exception {
        when(service.listar(null, null, null, null, null, 0, 20)).thenReturn(VAZIA);

        mockMvc.perform(get(BASE + "?tipoAvaliador=&nota=&dataInicio=&dataFim=&usuarioId=&pagina=&tamanho=")
                        .with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItens").value(0));

        verify(service).listar(null, null, null, null, null, 0, 20);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
            "tipoAvaliador, ADMIN",
            "tipoAvaliador, cliente",
            "nota, cinco",
            "nota, 4.5",
            "dataInicio, 28/11/2026",
            "dataFim, 2026-02-30",
            "usuarioId, 123",
            "pagina, primeira",
            "tamanho, dez"
    })
    @DisplayName("Parâmetro que não converte: 400 no formato de erro da API, sem chegar ao serviço")
    void parametroInvalido400(String nome, String valor) throws Exception {
        mockMvc.perform(get(BASE).param(nome, valor).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE));

        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 6})
    @DisplayName("Nota fora de 1 a 5: chega ao serviço como veio, e a recusa dele sai como 400 de regra de negócio")
    void notaForaDoLimite400(int nota) throws Exception {
        when(service.listar(null, nota, null, null, null, 0, 20))
                .thenThrow(new RegraDeNegocioException("A nota deve ser de 1 a 5"));

        mockMvc.perform(get(BASE).param("nota", String.valueOf(nota)).with(token(novoAdmin())))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", BASE))
                .andExpect(jsonPath("$.mensagem").value("A nota deve ser de 1 a 5"));
    }
}
