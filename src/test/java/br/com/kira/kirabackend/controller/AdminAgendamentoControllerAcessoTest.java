package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.enums.FormaPagamento;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminAgendamentoResponse;
import br.com.kira.kirabackend.dto.response.AdminContaRefResponse;
import br.com.kira.kirabackend.dto.response.MensagemResponse;
import br.com.kira.kirabackend.dto.response.PaginaResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.AdminAgendamentoService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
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

@WebMvcTest(controllers = AdminAgendamentoController.class)
@Import(SecurityConfig.class)
class AdminAgendamentoControllerAcessoTest extends BaseAcessoWeb {

    private static final String BASE = "/api/admin/agendamentos";
    private static final UUID AGENDAMENTO = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CLIENTE = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID ESTUDIO = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final String MENSAGENS = BASE + "/" + AGENDAMENTO + "/mensagens";

    @MockBean
    private AdminAgendamentoService service;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    private static AdminAgendamentoResponse agendamento(String funcionaria, FormaPagamento formaPagamento) {
        return new AdminAgendamentoResponse(
                AGENDAMENTO, StatusAgendamento.CONCLUIDO,
                LocalDateTime.of(2026, 11, 28, 14, 0), LocalDateTime.of(2026, 11, 28, 15, 0),
                new BigDecimal("80.00"), formaPagamento,
                new AdminContaRefResponse(CLIENTE, "Ana Souza"), new AdminContaRefResponse(ESTUDIO, "Estúdio Bela"),
                "Corte feminino", funcionaria, LocalDateTime.of(2026, 11, 20, 10, 0));
    }

    private static PaginaResponse<AdminAgendamentoResponse> pagina(AdminAgendamentoResponse item) {
        return new PaginaResponse<>(List.of(item), 0, 20, 1, 1);
    }

    // ---------- lista ----------

    @Test
    @DisplayName("Sem token ou com token recusado: 401 na lista e na conversa")
    void semToken401() throws Exception {
        mockMvc.perform(get(BASE)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(BASE).with(tokenInvalido())).andExpect(status().isUnauthorized());
        mockMvc.perform(get(MENSAGENS)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(MENSAGENS).with(tokenInvalido())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 na lista e na conversa, sem chegar ao serviço")
    void naoAdmin403() throws Exception {
        for (var usuario : List.of(novaCliente(), novaEmpresa())) {
            mockMvc.perform(get(BASE).with(token(usuario))).andExpect(status().isForbidden());
            mockMvc.perform(get(MENSAGENS).with(token(usuario))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Admin lista sem filtros: página 0 de 20, e o JSON é exatamente o do contrato (sem as observações)")
    void adminLista() throws Exception {
        when(service.listar(null, null, null, null, 0, 20))
                .thenReturn(pagina(agendamento("Bia", FormaPagamento.PIX)));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                // Comparação estrita: um campo a mais (como "observacoes") ou a menos reprova
                .andExpect(content().json("""
                        {
                          "itens": [
                            {
                              "id": "11111111-1111-1111-1111-111111111111", "status": "CONCLUIDO",
                              "dataHoraInicio": "2026-11-28T14:00:00", "dataHoraFim": "2026-11-28T15:00:00",
                              "valor": 80.00, "formaPagamento": "PIX",
                              "cliente": { "id": "22222222-2222-2222-2222-222222222222", "nome": "Ana Souza" },
                              "estudio": { "id": "33333333-3333-3333-3333-333333333333", "nome": "Estúdio Bela" },
                              "servico": "Corte feminino", "funcionaria": "Bia",
                              "dataCriacao": "2026-11-20T10:00:00"
                            }
                          ],
                          "pagina": 0, "tamanho": 20, "totalItens": 1, "totalPaginas": 1
                        }
                        """, true));
    }

    @Test
    @DisplayName("Sem funcionária e sem forma de pagamento: os campos vêm no JSON com valor nulo")
    void camposOpcionaisNulos() throws Exception {
        when(service.listar(null, null, null, null, 0, 20)).thenReturn(pagina(agendamento(null, null)));

        mockMvc.perform(get(BASE).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens[0].funcionaria").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].formaPagamento").value(nullValue()))
                .andExpect(jsonPath("$.itens[0].servico").value("Corte feminino"));
    }

    @Test
    @DisplayName("Admin lista com filtros: status, período, conta e página chegam ao serviço já convertidos")
    void adminListaComFiltros() throws Exception {
        when(service.listar(StatusAgendamento.CANCELADO, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30),
                CLIENTE, 2, 50)).thenReturn(new PaginaResponse<>(List.of(), 2, 50, 0, 0));

        mockMvc.perform(get(BASE).with(token(novoAdmin()))
                        .param("status", "CANCELADO")
                        .param("dataInicio", "2026-11-01")
                        .param("dataFim", "2026-11-30")
                        .param("usuarioId", CLIENTE.toString())
                        .param("pagina", "2")
                        .param("tamanho", "50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.itens").isEmpty())
                .andExpect(jsonPath("$.pagina").value(2))
                .andExpect(jsonPath("$.tamanho").value(50));
    }

    @Test
    @DisplayName("Filtros enviados em branco (status=&dataInicio=...) valem como não informados")
    void filtrosEmBranco() throws Exception {
        when(service.listar(null, null, null, null, 0, 20)).thenReturn(new PaginaResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get(BASE + "?status=&dataInicio=&dataFim=&usuarioId=&pagina=&tamanho=")
                        .with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalItens").value(0));

        verify(service).listar(null, null, null, null, 0, 20);
    }

    @ParameterizedTest(name = "{0}={1}")
    @CsvSource({
            "status, ATRASADO",
            "status, concluido",
            "dataInicio, 28/11/2026",
            "dataFim, 2026-11-31",
            "usuarioId, nao-e-uuid",
            "pagina, primeira",
            "tamanho, 2.5"
    })
    @DisplayName("Parâmetro que não converte: 400 no formato de erro da API, sem chegar ao serviço")
    void parametroInvalido400(String nome, String valor) throws Exception {
        mockMvc.perform(get(BASE).param(nome, valor).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", BASE));

        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Recusa do serviço (fim antes do início): 400 de regra de negócio, com a mensagem")
    void periodoInvertido400() throws Exception {
        String mensagem = "A data de fim deve ser igual ou posterior à data de início";
        when(service.listar(null, LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1), null, 0, 20))
                .thenThrow(new RegraDeNegocioException(mensagem));

        mockMvc.perform(get(BASE).param("dataInicio", "2026-11-30").param("dataFim", "2026-11-01")
                        .with(token(novoAdmin())))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", BASE))
                .andExpect(jsonPath("$.mensagem").value(mensagem));
    }

    // ---------- conversa de um agendamento ----------

    @Test
    @DisplayName("Admin lê a conversa: 200 com as mensagens na ordem do serviço, e o admin logado vai junto")
    void adminLeAConversa() throws Exception {
        Admin admin = novoAdmin();
        UUID primeira = UUID.fromString("44444444-4444-4444-4444-444444444444");
        UUID segunda = UUID.fromString("55555555-5555-5555-5555-555555555555");
        when(service.listarMensagens(AGENDAMENTO, admin.getId())).thenReturn(List.of(
                new MensagemResponse(primeira, AGENDAMENTO, CLIENTE, "Ana Souza", "Posso levar minha filha?", false,
                        LocalDateTime.of(2026, 11, 27, 9, 0)),
                new MensagemResponse(segunda, AGENDAMENTO, ESTUDIO, "Estúdio Bela", "Pode sim", true,
                        LocalDateTime.of(2026, 11, 27, 9, 5))));

        mockMvc.perform(get(MENSAGENS).with(token(admin)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        [
                          {
                            "id": "44444444-4444-4444-4444-444444444444",
                            "agendamentoId": "11111111-1111-1111-1111-111111111111",
                            "remetenteId": "22222222-2222-2222-2222-222222222222", "nomeRemetente": "Ana Souza",
                            "conteudo": "Posso levar minha filha?", "lida": false, "dataEnvio": "2026-11-27T09:00:00"
                          },
                          {
                            "id": "55555555-5555-5555-5555-555555555555",
                            "agendamentoId": "11111111-1111-1111-1111-111111111111",
                            "remetenteId": "33333333-3333-3333-3333-333333333333", "nomeRemetente": "Estúdio Bela",
                            "conteudo": "Pode sim", "lida": true, "dataEnvio": "2026-11-27T09:05:00"
                          }
                        ]
                        """, true));

        verify(service).listarMensagens(AGENDAMENTO, admin.getId());
    }

    @Test
    @DisplayName("Agendamento sem mensagens: 200 com a lista vazia")
    void conversaVazia() throws Exception {
        Admin admin = novoAdmin();
        when(service.listarMensagens(AGENDAMENTO, admin.getId())).thenReturn(List.of());

        mockMvc.perform(get(MENSAGENS).with(token(admin)))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", true));
    }

    @Test
    @DisplayName("Conversa de agendamento que não existe: 404 no formato de erro da API")
    void conversaDeAgendamentoInexistente404() throws Exception {
        Admin admin = novoAdmin();
        when(service.listarMensagens(AGENDAMENTO, admin.getId()))
                .thenThrow(new RecursoNaoEncontradoException("Agendamento não encontrado"));

        mockMvc.perform(get(MENSAGENS).with(token(admin)))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", MENSAGENS))
                .andExpect(jsonPath("$.mensagem").value("Agendamento não encontrado"));
    }

    @Test
    @DisplayName("Conversa com id que não é UUID: 400, sem chegar ao serviço")
    void conversaComIdInvalido400() throws Exception {
        String caminho = BASE + "/nao-e-uuid/mensagens";

        mockMvc.perform(get(caminho).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", caminho));

        verifyNoInteractions(service);
    }
}
