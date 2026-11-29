package br.com.kira.kirabackend.dto.request;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Avaliação: comentário com termos ofensivos não é publicado (UC10 E1)")
class SemTermosOfensivosTest {

    private static ValidatorFactory fabrica;
    private static Validator validator;

    @BeforeAll
    static void criarValidator() {
        fabrica = Validation.buildDefaultValidatorFactory();
        validator = fabrica.getValidator();
    }

    @AfterAll
    static void fecharValidator() {
        fabrica.close();
    }

    private static boolean ofensivo(String texto) {
        return SemTermosOfensivos.Validador.temTermoOfensivo(texto);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Atendimento ótimo, voltarei com certeza!",
            "Fiz o curso de unhas e a profissional é excelente.",
            "Computador da recepção travou, mas resolveram rápido.",
            "Cheguei de Cuiabá e fui muito bem atendida.",
            "Disputa boa entre os estúdios da região, esse ganhou.",
            "Demorou um pouco, nota 3."
    })
    @DisplayName("Comentário normal é aceito, mesmo com palavras que contêm um termo dentro delas")
    void comentarioNormal(String texto) {
        assertFalse(ofensivo(texto));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "Que merda de atendimento",
            "A atendente é uma IDIOTA",
            "Profissional desgraçada",
            "Serviço uma merdaaaa",
            "m3rd4 de lugar",
            "idiota!",
            "Atendimento... porra, que demora"
    })
    @DisplayName("Termo ofensivo é recusado, com maiúsculas, acentos, letras repetidas, números no lugar de letras e pontuação")
    void comentarioOfensivo(String texto) {
        assertTrue(ofensivo(texto));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("Comentário ausente ou em branco é aceito: o comentário é opcional")
    void semComentario(String texto) {
        assertTrue(new SemTermosOfensivos.Validador().isValid(texto, null));
    }

    @Test
    @DisplayName("Na avaliação, o erro vem no campo comentario com a mensagem para revisar o texto")
    void mensagemNoCampoComentario() {
        var avaliacao = new AvaliacaoRequest(UUID.randomUUID(), 1, "Que merda de atendimento");

        Set<String> violacoes = validator.validate(avaliacao).stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.toSet());

        assertEquals(Set.of("comentario: O comentário tem termos ofensivos. Revise o texto para publicar a avaliação."),
                violacoes);
    }
}
