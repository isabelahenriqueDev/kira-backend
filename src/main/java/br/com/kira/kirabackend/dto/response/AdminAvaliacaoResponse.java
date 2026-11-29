package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.TipoAvaliador;

import java.time.LocalDateTime;
import java.util.UUID;

/** Avaliação na lista do admin. O tipoAvaliador diz quem escreveu: a cliente (CLIENTE) ou o estúdio (EMPRESA). */
public record AdminAvaliacaoResponse(
        UUID id,
        Integer nota,
        String comentario,
        TipoAvaliador tipoAvaliador,
        AdminContaRefResponse cliente,
        AdminContaRefResponse estudio,
        UUID agendamentoId,
        LocalDateTime dataCriacao
) {}
