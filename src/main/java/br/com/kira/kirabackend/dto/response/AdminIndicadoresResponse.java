package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.StatusAgendamento;

import java.time.LocalDate;
import java.util.Map;

/** Números gerais da plataforma para o admin. Só contagens: nenhum dado de pessoa sai daqui. */
public record AdminIndicadoresResponse(
        // O período volta como veio: nulo no lado que o admin não informou
        LocalDate dataInicio,
        LocalDate dataFim,
        Usuarios usuarios,
        // Sempre com todos os status, na ordem do enum, com zero quando não há
        Map<StatusAgendamento, Long> agendamentosPorStatus,
        long totalAgendamentos,
        long avaliacoes,
        long verificacoesEmAnalise
) {

    /** Contas que não foram excluídas. A bloqueada conta; a de admin, não. */
    public record Usuarios(long clientes, long estudios) {}
}
