package br.com.kira.kirabackend.dto.request;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Texto sem termos ofensivos da lista {@code moderacao/termos-ofensivos.txt} (UC10 E1).
 * Compara palavras inteiras, sem diferenciar maiúsculas e acentos, juntando letras repetidas ("merdaaa")
 * e trocando números comuns por letras ("m3rda"). Palavra que só contém um termo ("curso") é aceita.
 * Texto ausente ou em branco é aceito aqui: o comentário é opcional.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SemTermosOfensivos.Validador.class)
public @interface SemTermosOfensivos {

    String message() default "O comentário tem termos ofensivos. Revise o texto para publicar a avaliação.";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<SemTermosOfensivos, String> {

        private static final String LISTA = "/moderacao/termos-ofensivos.txt";
        private static final Set<String> TERMOS = carregarTermos();

        @Override
        public boolean isValid(String texto, ConstraintValidatorContext contexto) {
            return texto == null || texto.isBlank() || !temTermoOfensivo(texto);
        }

        public static boolean temTermoOfensivo(String texto) {
            return Arrays.stream(normalizar(texto).split("[^a-z]+")).anyMatch(TERMOS::contains);
        }

        // Minúsculas, sem acento, números comuns como letras e letras repetidas juntas
        private static String normalizar(String texto) {
            String semAcento = Normalizer.normalize(texto.toLowerCase(), Normalizer.Form.NFD)
                    .replaceAll("\\p{M}", "");
            String comLetras = semAcento.replace('0', 'o').replace('1', 'i').replace('3', 'e')
                    .replace('4', 'a').replace('5', 's').replace('@', 'a').replace('$', 's');
            return comLetras.replaceAll("([a-z])\\1+", "$1");
        }

        private static Set<String> carregarTermos() {
            try (InputStream entrada = SemTermosOfensivos.class.getResourceAsStream(LISTA)) {
                if (entrada == null) {
                    throw new IllegalStateException("Lista de termos ofensivos não encontrada: " + LISTA);
                }
                BufferedReader leitor = new BufferedReader(new InputStreamReader(entrada, StandardCharsets.UTF_8));
                return leitor.lines()
                        .map(String::trim)
                        .filter(linha -> !linha.isEmpty() && !linha.startsWith("#"))
                        .map(Validador::normalizar)
                        .collect(Collectors.toUnmodifiableSet());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
