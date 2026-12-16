package com.zeno.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Password policy: 8-64 characters with at least one uppercase letter, one
 * lowercase letter, one digit and one special character (non-alphanumeric,
 * non-whitespace). The 64 character cap keeps passwords safely below BCrypt's
 * 72-byte input limit.
 */
@Documented
@Constraint(validatedBy = PasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidPassword {

    String message() default "Password must be 8-64 characters and include uppercase, lowercase, a number and a special character";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
