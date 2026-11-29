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
 * CNPJ com 14 dígitos e dígitos verificadores certos. Pontos, barra e traço são ignorados.
 * CNPJ ausente ou em branco é aceito aqui: o estúdio pode se cadastrar só com CPF.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CnpjValido.Validador.class)
public @interface CnpjValido {

    String message() default "CNPJ inválido";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<CnpjValido, String> {
        @Override
        public boolean isValid(String cnpj, ConstraintValidatorContext contexto) {
            return cnpj == null || cnpj.isBlank() || valido(cnpj);
        }

        public static boolean valido(String cnpj) {
            String d = cnpj.replaceAll("\\D", "");
            if (d.length() != 14 || d.chars().distinct().count() == 1) {
                return false;
            }
            return digito(d, 12) == d.charAt(12) - '0' && digito(d, 13) == d.charAt(13) - '0';
        }

        // Dígito verificador da posição: pesos de 2 a 9, da direita para a esquerda
        private static int digito(String d, int posicao) {
            int soma = 0;
            int peso = 2;
            for (int i = posicao - 1; i >= 0; i--) {
                soma += (d.charAt(i) - '0') * peso;
                peso = peso == 9 ? 2 : peso + 1;
            }
            int resto = soma % 11;
            return resto < 2 ? 0 : 11 - resto;
        }
    }
}
