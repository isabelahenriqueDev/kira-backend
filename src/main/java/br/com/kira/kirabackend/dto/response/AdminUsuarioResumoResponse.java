package br.com.kira.kirabackend.dto.response;

import br.com.kira.kirabackend.domain.enums.SituacaoConta;
import br.com.kira.kirabackend.domain.enums.StatusVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;

import java.time.LocalDateTime;
import java.util.UUID;

/** Conta na lista do admin. Só o que identifica a conta: documento, telefone e endereço ficam de fora (LGPD). */
public record AdminUsuarioResumoResponse(
        UUID id,
        String nome,
        String email,
        TipoUsuario tipo,
        boolean ativo,
        SituacaoConta situacao,
        // Status da tentativa mais recente; nulo para quem nunca enviou os documentos
        StatusVerificacao verificacao,
        LocalDateTime dataCriacao
) {}
