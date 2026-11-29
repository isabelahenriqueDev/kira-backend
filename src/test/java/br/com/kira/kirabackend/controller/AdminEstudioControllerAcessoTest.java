package br.com.kira.kirabackend.controller;

import br.com.kira.kirabackend.config.SecurityConfig;
import br.com.kira.kirabackend.domain.entity.Admin;
import br.com.kira.kirabackend.domain.enums.CategoriaServico;
import br.com.kira.kirabackend.domain.enums.DiaSemana;
import br.com.kira.kirabackend.domain.enums.TipoEstabelecimento;
import br.com.kira.kirabackend.dto.response.AdminEstudioResponse;
import br.com.kira.kirabackend.exception.RecursoNaoEncontradoException;
import br.com.kira.kirabackend.service.AdminEstudioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = AdminEstudioController.class)
@Import(SecurityConfig.class)
class AdminEstudioControllerAcessoTest extends BaseAcessoWeb {

    private static final UUID ESTUDIO = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID SERVICO = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID FUNCIONARIA = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final String ROTA = "/api/admin/estudios/" + ESTUDIO;

    @MockBean
    private AdminEstudioService service;

    private static Admin novoAdmin() {
        Admin admin = new Admin();
        admin.setId(UUID.randomUUID());
        admin.setNome("Admin");
        admin.setEmail("admin-" + admin.getId() + "@kira.test");
        admin.setAtivo(true);
        return admin;
    }

    @Test
    @DisplayName("Sem token ou com token recusado: 401")
    void semToken401() throws Exception {
        mockMvc.perform(get(ROTA)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ROTA).with(tokenInvalido())).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Cliente e empresa: 403 sem chegar ao serviço, mesmo a empresa dona do estúdio")
    void naoAdmin403() throws Exception {
        var dona = novaEmpresa();
        dona.setId(ESTUDIO);
        for (var usuario : List.of(novaCliente(), novaEmpresa(), dona)) {
            mockMvc.perform(get(ROTA).with(token(usuario))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    @DisplayName("Admin vê o estúdio: o JSON é exatamente o do contrato (sem comissão, documento nem endereço completo)")
    void adminVe() throws Exception {
        when(service.buscar(ESTUDIO)).thenReturn(new AdminEstudioResponse(
                ESTUDIO, "Estúdio Bela", TipoEstabelecimento.ESTABELECIMENTO, "Cortes e escovas", "Cabelo, Unhas",
                "Goiânia", "GO", 4.6, 9, 12,
                List.of(new AdminEstudioResponse.Servico(
                        SERVICO, "Corte feminino", CategoriaServico.CABELO, new BigDecimal("80.00"), 60, true)),
                List.of(new AdminEstudioResponse.Funcionaria(FUNCIONARIA, "Bia", true)),
                List.of(new AdminEstudioResponse.Horario(DiaSemana.SEGUNDA, LocalTime.of(9, 0), LocalTime.of(18, 0)))));

        mockMvc.perform(get(ROTA).with(token(novoAdmin())))
                .andExpect(status().isOk())
                // Comparação estrita: um campo a mais (como "comissaoPercentual") ou a menos reprova
                .andExpect(content().json("""
                        {
                          "id": "11111111-1111-1111-1111-111111111111", "nome": "Estúdio Bela",
                          "tipoEstabelecimento": "ESTABELECIMENTO",
                          "descricao": "Cortes e escovas", "especialidades": "Cabelo, Unhas",
                          "cidade": "Goiânia", "estado": "GO",
                          "notaMedia": 4.6, "totalAvaliacoes": 9, "fotosPortfolio": 12,
                          "servicos": [
                            { "id": "22222222-2222-2222-2222-222222222222", "nome": "Corte feminino",
                              "categoria": "CABELO", "preco": 80.00, "duracaoMinutos": 60, "ativo": true }
                          ],
                          "funcionarias": [
                            { "id": "33333333-3333-3333-3333-333333333333", "nome": "Bia", "ativo": true }
                          ],
                          "horarios": [ { "diaSemana": "SEGUNDA", "horaInicio": "09:00:00", "horaFim": "18:00:00" } ]
                        }
                        """, true));
    }

    @Test
    @DisplayName("Estúdio sem avaliações e sem nada cadastrado: nota nula e listas vazias no JSON")
    void estudioVazio() throws Exception {
        when(service.buscar(ESTUDIO)).thenReturn(new AdminEstudioResponse(
                ESTUDIO, "Conta excluída", TipoEstabelecimento.AUTONOMA, null, null, null, null, null, 0, 0,
                List.of(), List.of(), List.of()));

        mockMvc.perform(get(ROTA).with(token(novoAdmin())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.notaMedia").value(nullValue()))
                .andExpect(jsonPath("$.cidade").value(nullValue()))
                .andExpect(jsonPath("$.totalAvaliacoes").value(0))
                .andExpect(jsonPath("$.servicos").isEmpty())
                .andExpect(jsonPath("$.funcionarias").isEmpty())
                .andExpect(jsonPath("$.horarios").isEmpty());
    }

    @Test
    @DisplayName("Estúdio que não existe (ou conta que não é estúdio): 404 no formato de erro da API")
    void naoEncontrado404() throws Exception {
        when(service.buscar(ESTUDIO)).thenThrow(new RecursoNaoEncontradoException("Estúdio não encontrado"));

        mockMvc.perform(get(ROTA).with(token(novoAdmin())))
                .andExpect(erro(404, "RECURSO_NAO_ENCONTRADO", ROTA))
                .andExpect(jsonPath("$.mensagem").value("Estúdio não encontrado"));
    }

    @Test
    @DisplayName("Id que não é UUID: 400, sem chegar ao serviço")
    void idInvalido400() throws Exception {
        String caminho = "/api/admin/estudios/nao-e-uuid";

        mockMvc.perform(get(caminho).with(token(novoAdmin())))
                .andExpect(erro(400, "REQUISICAO_INVALIDA", caminho));

        verifyNoInteractions(service);
    }
}
