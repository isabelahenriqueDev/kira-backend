package br.com.kira.kirabackend.dto.request;

import br.com.kira.kirabackend.domain.enums.FiltroVerificacao;
import br.com.kira.kirabackend.domain.enums.TipoUsuario;

/** Todos opcionais. `busca` procura no nome e no e-mail; `ativo = false` traz as bloqueadas e as excluídas. */
public record AdminUsuarioFiltro(
        String busca,
        TipoUsuario tipo,
        Boolean ativo,
        FiltroVerificacao verificacao
) {}
