package com.myinterview.service;

import com.myinterview.domain.Models;
import com.myinterview.repository.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Pure unit tests for demo-mode user registration and authentication.
 * No Spring context, no MySQL/Redis, no ports.
 */
class UserServiceTest {

    private UserService service;

    @BeforeEach
    void setUp() {
        service = new UserService(new BCryptPasswordEncoder(), mock(UserMapper.class), true);
    }

    @Test
    void registeredUserCanAuthenticate() {
        Models.User user = service.register("tester@example.com", null, "secret123");

        assertNotNull(user.id());
        assertEquals("tester@example.com", user.email());
        assertEquals("USER", user.role());

        Models.User authenticated = service.authenticate("tester@example.com", "secret123");
        assertEquals(user.id(), authenticated.id());
    }

    @Test
    void duplicateEmailRegistrationThrows() {
        service.register("dup@example.com", null, "password1");

        assertThrows(IllegalArgumentException.class,
                () -> service.register("dup@example.com", null, "password2"));
    }

    @Test
    void wrongPasswordThrows() {
        service.register("pass@example.com", null, "correct-password");

        assertThrows(IllegalArgumentException.class,
                () -> service.authenticate("pass@example.com", "wrong-password"));
    }
}
