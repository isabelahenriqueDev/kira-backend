package br.com.kira.kirabackend.domain.enums;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FiltroVerificacaoTest {

    private static Set<String> nomes(Enum<?>[] valores) {
        return Arrays.stream(valores).map(Enum::name).collect(Collectors.toSet());
    }

    @Test
    @DisplayName("O filtro tem todos os status de verificação, com o mesmo nome, e mais o SEM_VERIFICACAO")
    void acompanhaOsStatus() {
        // A lista do admin compara o nome do filtro com o status gravado: um status novo precisa entrar aqui também
        Set<String> esperados = new HashSet<>(nomes(StatusVerificacao.values()));
        esperados.add("SEM_VERIFICACAO");

        assertEquals(esperados, nomes(FiltroVerificacao.values()));
    }
}
