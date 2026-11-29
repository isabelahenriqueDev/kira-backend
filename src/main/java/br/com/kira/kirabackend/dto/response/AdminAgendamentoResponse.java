package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.FormaPagamento;
import br.com.kira.kirabackend.domain.enums.StatusAgendamento;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Agendamento na lista do admin. As observações não entram: são texto livre da cliente,
 * e o admin não precisa delas para acompanhar o atendimento.
 */
public record AdminAgendamentoResponse(
        UUID id,
        StatusAgendamento status,
        LocalDateTime dataHoraInicio,
        LocalDateTime dataHoraFim,
        BigDecimal valor,
        FormaPagamento formaPagamento,
        AdminContaRefResponse cliente,
        AdminContaRefResponse estudio,
        String servico,
        String funcionaria,
        LocalDateTime dataCriacao
) {}
