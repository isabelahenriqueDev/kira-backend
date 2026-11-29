package br.com.kira.kirabackend.observer;

import java.util.UUID;

/** A conta foi bloqueada pelo admin: as conexões ao vivo dela precisam ser encerradas. */
public record ContaBloqueadaEvent(UUID usuarioId) {}
