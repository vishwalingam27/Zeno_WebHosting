package com.zeno.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Username policy: 3-30 characters, starting with a letter and containing only
 * letters, digits and underscores. Usernames are stored lowercase and become
 * part of public hosting URLs.
 */
@Documented
@Constraint(validatedBy = UsernameValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidUsername {

    String message() default "Username must be 3-30 characters, start with a letter and contain only letters, numbers and underscores";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
