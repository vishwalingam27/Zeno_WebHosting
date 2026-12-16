package com.zeno.validation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PasswordValidatorTest {

    private final PasswordValidator validator = new PasswordValidator();

    @Test
    void acceptsStrongPasswords() {
        assertThat(validator.isValid("Str0ng!Pass", null)).isTrue();
        assertThat(validator.isValid("aA1!aaaa", null)).isTrue();
        assertThat(validator.isValid("Aa1#" + "x".repeat(60), null)).isTrue();
    }

    @Test
    void rejectsPasswordsBreakingPolicy() {
        assertThat(validator.isValid("Sh0rt!a", null)).isFalse(); // 7 characters
        assertThat(validator.isValid("Aa1!" + "x".repeat(61), null)).isFalse(); // 65 characters
        assertThat(validator.isValid("lowercase1!", null)).isFalse(); // no uppercase
        assertThat(validator.isValid("UPPERCASE1!", null)).isFalse(); // no lowercase
        assertThat(validator.isValid("NoDigits!!", null)).isFalse(); // no digit
        assertThat(validator.isValid("NoSpecial1", null)).isFalse(); // no special character
        assertThat(validator.isValid("With Space1", null)).isFalse(); // whitespace is not special
    }

    @Test
    void leavesNullAndEmptyForNotBlankToReport() {
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
    }
}
