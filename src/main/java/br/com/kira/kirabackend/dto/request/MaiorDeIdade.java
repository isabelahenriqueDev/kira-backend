package br.com.kira.kirabackend.dto.request;

import br.com.kira.kirabackend.util.KiraTimeZone;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.LocalDate;

/**
 * Pelo menos 18 anos completos hoje, no fuso de São Paulo (RN09).
 * Data ausente é aceita aqui: quem exige o campo é o {@code @NotNull}.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = MaiorDeIdade.Validador.class)
public @interface MaiorDeIdade {

    int IDADE_MINIMA = 18;

    String message() default "É preciso ter pelo menos 18 anos";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validador implements ConstraintValidator<MaiorDeIdade, LocalDate> {
        @Override
        public boolean isValid(LocalDate nascimento, ConstraintValidatorContext contexto) {
            return nascimento == null || maiorDeIdade(nascimento, LocalDate.now(KiraTimeZone.DEFAULT));
        }

        public static boolean maiorDeIdade(LocalDate nascimento, LocalDate hoje) {
            return !nascimento.plusYears(IDADE_MINIMA).isAfter(hoje);
        }
    }
}
