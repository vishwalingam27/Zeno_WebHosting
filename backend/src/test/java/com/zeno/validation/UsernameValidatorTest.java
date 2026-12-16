package com.zeno.validation;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UsernameValidatorTest {

    private final UsernameValidator validator = new UsernameValidator();

    @Test
    void acceptsValidUsernames() {
        assertThat(validator.isValid("abc", null)).isTrue();
        assertThat(validator.isValid("Jane_Doe", null)).isTrue();
        assertThat(validator.isValid("user123", null)).isTrue();
        assertThat(validator.isValid("a" + "b".repeat(29), null)).isTrue();
    }

    @Test
    void rejectsInvalidUsernames() {
        assertThat(validator.isValid("ab", null)).isFalse(); // too short
        assertThat(validator.isValid("a" + "b".repeat(30), null)).isFalse(); // too long
        assertThat(validator.isValid("1alice", null)).isFalse(); // must start with a letter
        assertThat(validator.isValid("_alice", null)).isFalse(); // must start with a letter
        assertThat(validator.isValid("alice-doe", null)).isFalse(); // hyphen not allowed
        assertThat(validator.isValid("alice doe", null)).isFalse(); // spaces not allowed
        assertThat(validator.isValid("josé", null)).isFalse(); // ASCII only
    }

    @Test
    void leavesNullAndEmptyForNotBlankToReport() {
        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
    }
}
