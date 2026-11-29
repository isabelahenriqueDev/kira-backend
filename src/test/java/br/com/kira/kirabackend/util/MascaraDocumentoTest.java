package br.com.kira.kirabackend.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class MascaraDocumentoTest {

    @Test
    @DisplayName("CPF só com dígitos: esconde os três primeiros e os dois últimos")
    void cpfSemPontuacao() {
        assertEquals("***.982.247-**", MascaraDocumento.mascarar("52998224725"));
    }

    @Test
    @DisplayName("CPF com pontos e traço: a máscara é a mesma do CPF só com dígitos")
    void cpfComPontuacao() {
        assertEquals("***.982.247-**", MascaraDocumento.mascarar("529.982.247-25"));
    }

    @Test
    @DisplayName("CNPJ só com dígitos: esconde os dois primeiros e os dois últimos")
    void cnpjSemPontuacao() {
        assertEquals("**.444.777/0001-**", MascaraDocumento.mascarar("11444777000161"));
    }

    @Test
    @DisplayName("CNPJ com pontos, barra e traço: a máscara é a mesma do CNPJ só com dígitos")
    void cnpjComPontuacao() {
        assertEquals("**.444.777/0001-**", MascaraDocumento.mascarar("11.444.777/0001-61"));
    }

    @Test
    @DisplayName("Espaços em volta do documento não mudam a máscara")
    void comEspacos() {
        assertEquals("***.982.247-**", MascaraDocumento.mascarar(" 529.982.247-25 "));
    }

    @Test
    @DisplayName("Zeros à esquerda fazem parte do documento e continuam na conta dos dígitos")
    void zerosAEsquerda() {
        assertEquals("***.123.456-**", MascaraDocumento.mascarar("00012345678"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    @DisplayName("Sem documento (nulo, vazio ou em branco): devolve nulo")
    void semDocumento(String documento) {
        assertNull(MascaraDocumento.mascarar(documento));
    }

    @ParameterizedTest
    @ValueSource(strings = {"1", "5299822472", "529982247250", "1144477700016", "114447770001611", "529.982.247", "---"})
    @DisplayName("Tamanho que não é de CPF nem de CNPJ: devolve nulo, nunca o valor como veio")
    void tamanhoInesperado(String documento) {
        assertNull(MascaraDocumento.mascarar(documento));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "5299822472a", "529982247259x", "CPF 52998224725", "12ABC34501DE35"})
    @DisplayName("Valor com letras não é documento: devolve nulo, mesmo com 11 ou 14 dígitos no meio")
    void comLetras(String documento) {
        assertNull(MascaraDocumento.mascarar(documento));
    }

    @Test
    @DisplayName("O valor que a conta excluída recebe no lugar do CPF não é mascarado como se fosse um CPF")
    void valorDaContaExcluida() {
        // "X" e 13 caracteres aleatórios, como em ExclusaoContaService; este tem 11 dígitos
        assertNull(MascaraDocumento.mascarar("X12345678901ab"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"52998224725", "529.982.247-25", "11444777000161", "11.444.777/0001-61"})
    @DisplayName("O resultado nunca traz os dígitos escondidos nem o documento inteiro")
    void naoVazaOQueEsconde(String documento) {
        String digitos = documento.replaceAll("\\D", "");
        String mascarado = MascaraDocumento.mascarar(documento);
        String visiveis = mascarado.replaceAll("\\D", "");
        int escondidosNoComeco = digitos.length() == 11 ? 3 : 2;

        assertEquals(digitos.substring(escondidosNoComeco, digitos.length() - 2), visiveis);
        assertFalse(mascarado.contains(documento));
        assertFalse(mascarado.contains(digitos));
    }
}
