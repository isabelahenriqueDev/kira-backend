package br.com.kira.kirabackend.domain.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UsuarioTest {

    private static Cliente clienteComEmail(String email) {
        Cliente cliente = new Cliente();
        cliente.setEmail(email);
        return cliente;
    }

    @Test
    @DisplayName("Conta com o e-mail que a exclusão grava é reconhecida como excluída")
    void contaExcluida() {
        Cliente cliente = clienteComEmail(Usuario.PREFIXO_EMAIL_CONTA_EXCLUIDA + UUID.randomUUID());
        cliente.setAtivo(false);

        assertTrue(cliente.foiExcluida());
    }

    @Test
    @DisplayName("Conta bloqueada mantém o e-mail de verdade: não é excluída")
    void contaBloqueadaNaoEExcluida() {
        Cliente cliente = clienteComEmail("ana@kira.test");
        cliente.setAtivo(false);

        assertFalse(cliente.foiExcluida());
    }

    @Test
    @DisplayName("E-mail de verdade que começa igual ao da conta excluída não é confundido com ela")
    void emailParecidoNaoEExcluida() {
        assertFalse(clienteComEmail("conta-excluida-123@gmail.com").foiExcluida());
    }

    @Test
    @DisplayName("Conta ainda sem e-mail não é excluída")
    void semEmailNaoEExcluida() {
        assertFalse(clienteComEmail(null).foiExcluida());
    }
}
