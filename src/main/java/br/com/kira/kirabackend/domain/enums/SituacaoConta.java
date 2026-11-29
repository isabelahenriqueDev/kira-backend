package br.com.kira.kirabackend.domain.enums;

/** Como a conta aparece para o admin. Bloqueada e excluída têm as duas ativo = false no banco. */
public enum SituacaoConta {
    ATIVA,
    /** Desativada pelo admin: mantém os dados e pode ser reativada. */
    BLOQUEADA,
    /** Excluída a pedido da própria pessoa (LGPD): anonimizada, não volta a valer. */
    EXCLUIDA;

    /** A exclusão vem primeiro: uma conta excluída nunca aparece como ativa nem como bloqueada. */
    public static SituacaoConta de(boolean ativa, boolean excluida) {
        if (excluida) {
            return EXCLUIDA;
        }
        return ativa ? ATIVA : BLOQUEADA;
    }
}
