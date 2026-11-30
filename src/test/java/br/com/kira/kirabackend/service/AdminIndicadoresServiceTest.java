package br.com.kira.kirabackend.service;

import br.com.kira.kirabackend.domain.enums.StatusAgendamento;
import br.com.kira.kirabackend.dto.response.AdminIndicadoresResponse;
import br.com.kira.kirabackend.exception.RegraDeNegocioException;
import br.com.kira.kirabackend.repository.AdminIndicadoresRepository;
import br.com.kira.kirabackend.repository.AdminIndicadoresRepository.Totais;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminIndicadoresServiceTest {

    private static final Totais SEM_NADA = new Totais(0, 0, 0, 0);

    @Mock
    private AdminIndicadoresRepository repository;

    @InjectMocks
    private AdminIndicadoresService service;

    /** O que o banco devolveria no período [inicio, fim). */
    private void noPeriodo(LocalDateTime inicio, LocalDateTime fim, Totais totais,
                           Map<StatusAgendamento, Long> agendamentos) {
        when(repository.totais(inicio, fim)).thenReturn(totais);
        when(repository.agendamentosPorStatus(inicio, fim)).thenReturn(agendamentos);
    }

    @Test
    @DisplayName("Sem datas: consulta sem período nenhum e devolve as duas datas nulas")
    void semDatas() {
        noPeriodo(null, null, SEM_NADA, Map.of());

        AdminIndicadoresResponse resposta = service.gerar(null, null);

        assertNull(resposta.dataInicio());
        assertNull(resposta.dataFim());
        verify(repository).totais(null, null);
        verify(repository).agendamentosPorStatus(null, null);
    }

    @Test
    @DisplayName("Com as duas datas: vai da meia-noite do início até a meia-noite seguinte ao fim")
    void comAsDuasDatas() {
        LocalDateTime inicio = LocalDateTime.of(2026, 11, 1, 0, 0);
        LocalDateTime fim = LocalDateTime.of(2026, 12, 1, 0, 0);
        noPeriodo(inicio, fim, SEM_NADA, Map.of());

        AdminIndicadoresResponse resposta = service.gerar(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));

        // As datas voltam como vieram, e não com o dia a mais usado na consulta
        assertEquals(LocalDate.of(2026, 11, 1), resposta.dataInicio());
        assertEquals(LocalDate.of(2026, 11, 30), resposta.dataFim());
        verify(repository).totais(inicio, fim);
        verify(repository).agendamentosPorStatus(inicio, fim);
    }

    @Test
    @DisplayName("Só o início: o fim do período fica aberto")
    void soOInicio() {
        LocalDateTime inicio = LocalDateTime.of(2026, 11, 10, 0, 0);
        noPeriodo(inicio, null, SEM_NADA, Map.of());

        AdminIndicadoresResponse resposta = service.gerar(LocalDate.of(2026, 11, 10), null);

        assertEquals(LocalDate.of(2026, 11, 10), resposta.dataInicio());
        assertNull(resposta.dataFim());
        verify(repository).totais(inicio, null);
    }

    @Test
    @DisplayName("Só o fim: o início fica aberto e o dia do fim entra inteiro")
    void soOFim() {
        LocalDateTime fim = LocalDateTime.of(2026, 11, 11, 0, 0);
        noPeriodo(null, fim, SEM_NADA, Map.of());

        AdminIndicadoresResponse resposta = service.gerar(null, LocalDate.of(2026, 11, 10));

        assertNull(resposta.dataInicio());
        assertEquals(LocalDate.of(2026, 11, 10), resposta.dataFim());
        verify(repository).totais(null, fim);
    }

    @Test
    @DisplayName("Início e fim no mesmo dia: é aceito e cobre aquele dia inteiro")
    void mesmoDia() {
        LocalDateTime inicio = LocalDateTime.of(2026, 11, 10, 0, 0);
        LocalDateTime fim = LocalDateTime.of(2026, 11, 11, 0, 0);
        noPeriodo(inicio, fim, SEM_NADA, Map.of());

        service.gerar(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 10));

        verify(repository).totais(inicio, fim);
    }

    @Test
    @DisplayName("Fim antes do início: recusa com a mensagem do painel da empresa, sem consultar o banco")
    void periodoInvertido() {
        LocalDate inicio = LocalDate.of(2026, 11, 10);
        LocalDate fim = LocalDate.of(2026, 11, 9);

        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class, () -> service.gerar(inicio, fim));

        assertEquals("A data de fim deve ser igual ou posterior à data de início", erro.getMessage());
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("Data no último dia que o Java aceita: recusa com 400, em vez de estourar ao somar o dia do fim")
    void dataForaDoCalendario() {
        RegraDeNegocioException erro = assertThrows(RegraDeNegocioException.class,
                () -> service.gerar(null, LocalDate.MAX));

        assertEquals("As datas devem estar entre os anos 1 e 9999", erro.getMessage());
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("Todos os status de agendamento aparecem, na ordem do enum, com zero nos que não têm nenhum")
    void todosOsStatus() {
        noPeriodo(null, null, SEM_NADA, Map.of(StatusAgendamento.CONCLUIDO, 7L, StatusAgendamento.PENDENTE, 3L));

        Map<StatusAgendamento, Long> porStatus = service.gerar(null, null).agendamentosPorStatus();

        assertEquals(List.of(StatusAgendamento.values()), List.copyOf(porStatus.keySet()));
        assertEquals(3L, porStatus.get(StatusAgendamento.PENDENTE));
        assertEquals(7L, porStatus.get(StatusAgendamento.CONCLUIDO));
        assertEquals(0L, porStatus.get(StatusAgendamento.CONFIRMADO));
        assertEquals(0L, porStatus.get(StatusAgendamento.CHEGADA_CONFIRMADA));
        assertEquals(0L, porStatus.get(StatusAgendamento.CANCELADO));
        assertEquals(0L, porStatus.get(StatusAgendamento.REAGENDADO));
    }

    @Test
    @DisplayName("Sem nenhum agendamento: todos os status com zero e total zero")
    void semAgendamentos() {
        noPeriodo(null, null, SEM_NADA, Map.of());

        AdminIndicadoresResponse resposta = service.gerar(null, null);

        assertEquals(StatusAgendamento.values().length, resposta.agendamentosPorStatus().size());
        assertEquals(0, resposta.totalAgendamentos());
    }

    @Test
    @DisplayName("O total de agendamentos é a soma de todos os status")
    void totalDeAgendamentos() {
        noPeriodo(null, null, SEM_NADA, Map.of(
                StatusAgendamento.PENDENTE, 3L, StatusAgendamento.CONFIRMADO, 2L,
                StatusAgendamento.CANCELADO, 1L, StatusAgendamento.CONCLUIDO, 7L));

        assertEquals(13, service.gerar(null, null).totalAgendamentos());
    }

    @Test
    @DisplayName("Contas, avaliações e verificações em análise saem como o banco contou")
    void montaOsTotais() {
        noPeriodo(null, null, new Totais(12, 5, 6, 1), Map.of());

        AdminIndicadoresResponse resposta = service.gerar(null, null);

        assertEquals(new AdminIndicadoresResponse.Usuarios(12, 5), resposta.usuarios());
        assertEquals(6, resposta.avaliacoes());
        assertEquals(1, resposta.verificacoesEmAnalise());
    }
}
