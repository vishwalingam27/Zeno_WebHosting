package com.zeno.repository;

import com.zeno.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * Persistence access for {@link User} accounts.
 */
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Exact, indexed lookup used by the hosting engine (usernames are stored lowercase).
     */
    Optional<User> findByUsername(String username);

    Optional<User> findByUsernameIgnoreCase(String username);

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByUsernameIgnoreCase(String username);

    boolean existsByEmailIgnoreCase(String email);
}
