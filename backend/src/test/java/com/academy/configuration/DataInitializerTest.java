package com.academy.configuration;

import com.academy.user.User;
import com.academy.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DataInitializerTest {

    private AppProperties properties;
    private UserRepository userRepository;
    private PasswordEncoder passwordEncoder;
    private DataInitializer initializer;

    @BeforeEach
    void setUp() {
        properties = new AppProperties();
        properties.getSeed().setOnly(false);
        properties.getBootstrapAdmin().setEmail("new-admin@test.local");
        properties.getBootstrapAdmin().setPassword("NewPassword123");
        properties.getBootstrapAdmin().setDisplayName("New Admin");
        userRepository = mock(UserRepository.class);
        passwordEncoder = new BCryptPasswordEncoder();
        initializer = new DataInitializer(properties, userRepository, passwordEncoder, mock(com.academy.ai.AiProviderConfigurationRepository.class));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void createsConfiguredAdminAndDeactivatesOldBootstrapAdmin() {
        User oldAdmin = new User();
        oldAdmin.setId(1L);
        oldAdmin.setEmail("old-admin@test.local");
        oldAdmin.setPasswordHash(passwordEncoder.encode("OldPassword123"));
        oldAdmin.setRole("ADMIN");
        oldAdmin.setActive(true);
        oldAdmin.setDisplayName("Old Admin");
        User normalUser = new User();
        normalUser.setId(2L);
        normalUser.setEmail("user@test.local");
        normalUser.setPasswordHash(passwordEncoder.encode("UserPassword123"));
        normalUser.setRole("USER");
        normalUser.setActive(true);

        when(userRepository.findByEmailIgnoreCase("new-admin@test.local")).thenReturn(Optional.empty());
        List<User> users = new ArrayList<>(List.of(oldAdmin, normalUser));
        when(userRepository.findAll()).thenAnswer(inv -> users);

        initializer.run(null);

        assertFalse(oldAdmin.isActive());
        assertTrue(normalUser.isActive());
        verify(userRepository).findByEmailIgnoreCase("new-admin@test.local");
    }

    @Test
    void updatesPasswordForExistingConfiguredAdminAndDeactivatesOtherAdmins() {
        User existing = new User();
        existing.setId(10L);
        existing.setEmail("new-admin@test.local");
        existing.setPasswordHash(passwordEncoder.encode("OldPassword123"));
        existing.setRole("USER");
        existing.setActive(false);
        existing.setDisplayName("Old Name");
        User otherAdmin = new User();
        otherAdmin.setId(11L);
        otherAdmin.setEmail("another-admin@test.local");
        otherAdmin.setPasswordHash(passwordEncoder.encode("OtherPassword123"));
        otherAdmin.setRole("ADMIN");
        otherAdmin.setActive(true);

        when(userRepository.findByEmailIgnoreCase("new-admin@test.local")).thenReturn(Optional.of(existing));
        when(userRepository.findAll()).thenReturn(List.of(existing, otherAdmin));

        initializer.run(null);

        assertEquals("ADMIN", existing.getRole());
        assertTrue(existing.isActive());
        assertEquals("New Admin", existing.getDisplayName());
        assertTrue(passwordEncoder.matches("NewPassword123", existing.getPasswordHash()));
        assertFalse(passwordEncoder.matches("OldPassword123", existing.getPasswordHash()));
        assertFalse(otherAdmin.isActive());
    }

    @Test
    void doesNothingWhenBootstrapAdminIsNotConfigured() {
        properties.getBootstrapAdmin().setEmail("");
        properties.getBootstrapAdmin().setPassword("");
        initializer.run(null);
        verifyNoInteractions(userRepository);
    }
}
