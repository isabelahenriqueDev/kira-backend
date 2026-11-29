package br.com.kira.kirabackend.domain.enums;

/**
 * Mudanças no agendamento que a outra parte precisa saber. O código é o "tipo" que o app recebe no push.
 * Os avisos da cliente abrem a agenda dela; o do estúdio usa um tipo próprio, que o app trata como aviso
 * de conversa: o toque abre a conversa daquele agendamento.
 */
public enum TipoAvisoAgendamento {
    CONFIRMADO("AGENDAMENTO_CONFIRMADO", false),
    CANCELADO_PELO_ESTUDIO("AGENDAMENTO_CANCELADO", false),
    REMARCADO_PELO_ESTUDIO("AGENDAMENTO_REMARCADO", false),
    CANCELADO_PELA_CLIENTE("AGENDAMENTO_CANCELADO_PELA_CLIENTE", true),
    /** A cliente excluiu a conta: o aviso não leva o nome dela. */
    CANCELADO_CONTA_EXCLUIDA("AGENDAMENTO_CANCELADO_CONTA_EXCLUIDA", true);

    private final String codigo;
    private final boolean paraEstudio;

    TipoAvisoAgendamento(String codigo, boolean paraEstudio) {
        this.codigo = codigo;
        this.paraEstudio = paraEstudio;
    }

    public String getCodigo() {
        return codigo;
    }

    /** Verdadeiro quando o aviso vai para o estúdio; falso quando vai para a cliente. */
    public boolean isParaEstudio() {
        return paraEstudio;
    }
}
