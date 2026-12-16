package com.foodrush.api.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;
import java.lang.annotation.*;

@Documented
@Constraint(validatedBy = StrongPasswordValidator.class)
@Target({ ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT })
@Retention(RetentionPolicy.RUNTIME)
public @interface StrongPassword {
  String message() default "A senha deve ter no mínimo 8 caracteres, incluindo pelo menos 1 letra maiúscula e 1 caractere especial.";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
