package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminIndicadoresResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.service.AdminIndicadoresService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminIndicadoresController.class)
@Import(SecurityConfig.class)
class AdminIndicadoresControllerAcessoTest extends BaseAcessoWeb {

    private static final String ROTA = "/api/admin/indicadores";

    @MockBean
    private AdminIndicadoresService indicadoresService;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    /** Os números do exemplo do contrato do admin. */
    private static AdminIndicadoresResponse indicadores(LocalDate inicio, LocalDate fim) {
        Map<StatusAgendamento, Long> porStatus = new EnumMap<>(StatusAgendamento.class);
        porStatus.put(StatusAgendamento.PENDENTE, 3L);
        porStatus.put(StatusAgendamento.CONFIRMADO, 2L);
        porStatus.put(StatusAgendamento.CHEGADA_CONFIRMADA, 0L);
        porStatus.put(StatusAgendamento.CANCELADO, 1L);
        porStatus.put(StatusAgendamento.CONCLUIDO, 7L);
        porStatus.put(StatusAgendamento.REAGENDADO, 0L);
        return new AdminIndicadoresResponse(inicio, fim, new AdminIndicadoresResponse.Usuarios(12, 5),
                porStatus, 13, 6, 1);
    }

    @Test
    @DisplayName("Sem token ou com token recusado: 401")
    void semToken401() throws Exception {
        mockMvc.perform(get(ROTA)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ROTA).with(tokenInvalido())).andExpect(status().isUnauthorized());
        verifyNoInteractions(indicadoresService);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 sem chegar ao serviço")
    void naoAdmin403() throws Exception {
        for (var usuario : List.of(novaCliente(), novaEmpresa())) {
            mockMvc.perform(get(ROTA).with(token(usuario))).andExpect(status().isForbidden());
            mockMvc.perform(get(ROTA).param("dataInicio", "2026-11-01").with(token(usuario)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(indicadoresService);
    }

    @Test
    @DisplayName("Admin sem período: 200 com o JSON do contrato e as duas datas nulas")
    void adminSemPeriodo() throws Exception {
        when(indicadoresService.gerar(null, null)).thenReturn(indicadores(null, null));

        mockMvc.perform(get(ROTA).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "dataInicio": null,
                          "dataFim": null,
                          "usuarios": { "clientes": 12, "estudios": 5 },
                          "agendamentosPorStatus": {
                            "PENDENTE": 3, "CONFIRMADO": 2, "CHEGADA_CONFIRMADA": 0,
                            "CANCELADO": 1, "CONCLUIDO": 7, "REAGENDADO": 0
                          },
                          "totalAgendamentos": 13,
                          "avaliacoes": 6,
                          "verificacoesEmAnalise": 1
                        }
                        """, true));
    }

    @Test
    @DisplayName("Admin com período: as datas chegam ao serviço e voltam em ISO")
    void adminComPeriodo() throws Exception {
        LocalDate inicio = LocalDate.of(2026, 11, 1);
        LocalDate fim = LocalDate.of(2026, 11, 30);
        when(indicadoresService.gerar(inicio, fim)).thenReturn(indicadores(inicio, fim));

        mockMvc.perform(get(ROTA).param("dataInicio", "2026-11-01").param("dataFim", "2026-11-30")
                        .with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dataInicio").value("2026-11-01"))
                .andExpect(jsonPath("$.dataFim").value("2026-11-30"));
    }

    @Test
    @DisplayName("Admin com uma data só: a outra chega nula ao serviço")
    void adminComUmaDataSo() throws Exception {
        LocalDate dia = LocalDate.of(2026, 11, 10);
        when(indicadoresService.gerar(dia, null)).thenReturn(indicadores(dia, null));
        when(indicadoresService.gerar(null, dia)).thenReturn(indicadores(null, dia));

        mockMvc.perform(get(ROTA).param("dataInicio", "2026-11-10").with(token(novoAdmin())))
                .andExpect(status().isOk());
        mockMvc.perform(get(ROTA).param("dataFim", "2026-11-10").with(token(novoAdmin())))
                .andExpect(status().isOk());

        verify(indicadoresService).gerar(dia, null);
        verify(indicadoresService).gerar(null, dia);
    }

    @Test
    @DisplayName("Parâmetros de data vazios, como a tela manda sem filtro: valem como não informados")
    void datasVazias() throws Exception {
        when(indicadoresService.gerar(null, null)).thenReturn(indicadores(null, null));

        mockMvc.perform(get(ROTA).param("dataInicio", "").param("dataFim", "").with(token(novoAdmin())))
                .andExpect(status().isOk());

        verify(indicadoresService).gerar(null, null);
    }

    @ParameterizedTest
    @CsvSource({"dataInicio, 01/11/2026", "dataInicio, 2026-13-01", "dataFim, ontem", "dataFim, 2026-11-31"})
    @DisplayName("Data fora do formato ISO ou que não existe: 400 de requisição inválida")
    void dataInvalida400(String parametro, String valor) throws Exception {
        mockMvc.perform(get(ROTA).param(parametro, valor).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", ROTA));
        verifyNoInteractions(indicadoresService);
    }

    @Test
    @DisplayName("Fim antes do início: 400 de regra de negócio, com a mensagem do serviço")
    void periodoInvertido400() throws Exception {
        String mensagem = "A data de fim deve ser igual ou posterior à data de início";
        when(indicadoresService.gerar(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 9)))
                .thenThrow(new RegraDeNegocioException(mensagem));

        mockMvc.perform(get(ROTA).param("dataInicio", "2026-11-10").param("dataFim", "2026-11-09")
                        .with(token(novoAdmin())))
                .andExpect(erro(400, "REGRA_DE_NEGOCIO", ROTA))
                .andExpect(jsonPath("$.mensagem").value(mensagem));
    }
}
