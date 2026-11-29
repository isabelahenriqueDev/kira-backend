package br.com.kira.kirabackend.dto.request;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * CPF com 11 dígitos e dígitos verificadores certos. Pontos e traço são ignorados.
 * CPF ausente ou em branco é aceito aqui: quem exige o campo é o {@code @NotBlank}.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CpfValido.Validador.class)
public @interface CpfValido {

    String message() default "CPF inválido";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<CpfValido, String> {
        @Override
        public boolean isValid(String cpf, ConstraintValidatorContext contexto) {
            return cpf == null || cpf.isBlank() || valido(cpf);
        }

        public static boolean valido(String cpf) {
            String d = cpf.replaceAll("\\D", "");
            if (d.length() != 11 || d.chars().distinct().count() == 1) {
                return false;
            }
            return digito(d, 9) == d.charAt(9) - '0' && digito(d, 10) == d.charAt(10) - '0';
        }

        // Dígito verificador da posição: pesos de (posicao + 1) até 2
        private static int digito(String d, int posicao) {
            int soma = 0;
            for (int i = 0; i < posicao; i++) {
                soma += (d.charAt(i) - '0') * (posicao + 1 - i);
            }
            int resto = soma * 10 % 11;
            return resto == 10 ? 0 : resto;
        }
    }
}
