package br.com.kira.kirabackend.domain.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SituacaoContaTest {

    @Test
    @DisplayName("Conta ativa e não excluída: ATIVA")
    void ativa() {
        assertEquals(SituacaoConta.ATIVA, SituacaoConta.de(true, false));
    }

    @Test
    @DisplayName("Conta desativada que não foi excluída: BLOQUEADA")
    void bloqueada() {
        assertEquals(SituacaoConta.BLOQUEADA, SituacaoConta.de(false, false));
    }

    @Test
    @DisplayName("Conta excluída: EXCLUIDA, e não bloqueada, mesmo estando desativada")
    void excluida() {
        assertEquals(SituacaoConta.EXCLUIDA, SituacaoConta.de(false, true));
    }

    @Test
    @DisplayName("A exclusão vale mais que o campo ativo: excluída nunca aparece como ativa")
    void excluidaComAtivoLigado() {
        assertEquals(SituacaoConta.EXCLUIDA, SituacaoConta.de(true, true));
    }
}
