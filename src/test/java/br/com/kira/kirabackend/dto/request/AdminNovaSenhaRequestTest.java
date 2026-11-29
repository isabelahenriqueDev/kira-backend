package br.com.kira.kirabackend.dto.request;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AdminNovaSenhaRequestTest {

    private final Validator validador = Validation.buildDefaultValidatorFactory().getValidator();

    private List<String> mensagens(String senha) {
        return validador.validate(new AdminNovaSenhaRequest(senha)).stream()
                .map(ConstraintViolation::getMessage)
                .toList();
    }

    @Test
    @DisplayName("Senha de 8 caracteres, o mínimo do cadastro, é aceita")
    void aceitaOMinimo() {
        assertTrue(mensagens("Senha123").isEmpty());
    }

    @Test
    @DisplayName("Senha de 7 caracteres é recusada")
    void recusaAbaixoDoMinimo() {
        assertEquals(List.of("Senha deve ter no mínimo 8 caracteres"), mensagens("Senha12"));
    }

    @Test
    @DisplayName("Senha de 72 bytes, o limite do BCrypt, é aceita")
    void aceitaOLimiteDoBcrypt() {
        assertTrue(mensagens("a".repeat(72)).isEmpty());
    }

    @Test
    @DisplayName("Senha de 73 bytes é recusada: o BCrypt ignoraria o que passa de 72")
    void recusaAcimaDoLimiteDoBcrypt() {
        assertEquals(1, mensagens("a".repeat(73)).size());
    }

    @Test
    @DisplayName("O limite conta bytes: 37 letras com acento passam de 72")
    void letraComAcentoContaDois() {
        assertEquals(1, mensagens("ã".repeat(37)).size());
    }

    @Test
    @DisplayName("Senha ausente é recusada")
    void recusaAusente() {
        assertEquals(List.of("Nova senha é obrigatória"), mensagens(null));
    }

    @Test
    @DisplayName("Senha só de espaços é recusada")
    void recusaSoEspacos() {
        assertEquals(List.of("Nova senha é obrigatória"), mensagens(" ".repeat(10)));
    }

    @Test
    @DisplayName("O texto do objeto, que pode ir para um log, não mostra a senha")
    void toStringNaoMostraASenha() {
        String texto = new AdminNovaSenhaRequest("SenhaQueNaoPodeVazar1").toString();

        assertFalse(texto.contains("SenhaQueNaoPodeVazar1"), texto);
    }
}
