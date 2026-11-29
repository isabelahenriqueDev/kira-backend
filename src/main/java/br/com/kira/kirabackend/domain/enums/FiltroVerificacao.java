package br.com.kira.kirabackend.domain.enums;

/**
 * Filtro da lista de contas do admin pela situação da verificação de identidade: o status da tentativa
 * mais recente da pessoa, com os mesmos nomes de {@link StatusVerificacao}, ou nenhuma tentativa.
 */
public enum FiltroVerificacao {
    PENDING,
    VERIFIED,
    IN_REVIEW,
    REJECTED,
    /** Nunca enviou os documentos. */
    SEM_VERIFICACAO
}
