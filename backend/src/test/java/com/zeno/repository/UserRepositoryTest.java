package com.zeno.repository;

import com.zeno.entity.User;
import com.zeno.entity.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class UserRepositoryTest {

    @Autowired
    private UserRepository userRepository;

    private User newUser(String username, String email) {
        return new User(username, "Test User", email, "$2a$10$notarealhashusedonlyintests", UserRole.USER);
    }

    @Test
    void savesUserWithDefaultRoleAndAuditTimestamps() {
        User saved = userRepository.saveAndFlush(newUser("jane_doe", "jane@example.com"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getRole()).isEqualTo(UserRole.USER);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
        assertThat(saved.getPassword()).isNotBlank();
    }

    @Test
    void findsUsersCaseInsensitively() {
        userRepository.saveAndFlush(newUser("jane_doe", "jane@example.com"));

        assertThat(userRepository.findByUsername("jane_doe")).isPresent();
        assertThat(userRepository.findByUsernameIgnoreCase("JANE_DOE")).isPresent();
        assertThat(userRepository.findByEmailIgnoreCase("JANE@EXAMPLE.COM")).isPresent();
        assertThat(userRepository.findByUsernameIgnoreCase("nobody")).isEmpty();
        assertThat(userRepository.findByEmailIgnoreCase("nobody@example.com")).isEmpty();
        assertThat(userRepository.existsByUsernameIgnoreCase("Jane_Doe")).isTrue();
        assertThat(userRepository.existsByUsernameIgnoreCase("other")).isFalse();
        assertThat(userRepository.existsByEmailIgnoreCase("jane@example.com")).isTrue();
        assertThat(userRepository.existsByEmailIgnoreCase("other@example.com")).isFalse();
    }

    @Test
    void rejectsDuplicateUsername() {
        userRepository.saveAndFlush(newUser("jane_doe", "jane@example.com"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(newUser("jane_doe", "other@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicateEmail() {
        userRepository.saveAndFlush(newUser("jane_doe", "jane@example.com"));

        assertThatThrownBy(() -> userRepository.saveAndFlush(newUser("other_user", "jane@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
