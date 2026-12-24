package com.academy.auth;

import com.academy.auth.AuthDtos.RegisterRequest;
import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.configuration.AppProperties;
import com.academy.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthServiceRegistrationTest {

    @Test
    void publicRegistrationIsDisabledByDefaultAndDoesNotCreateUsers() {
        UserRepository repository = mock(UserRepository.class);
        AppProperties properties = new AppProperties();
        assertFalse(properties.getRegistration().isEnabled(),
                "public registration must be disabled by default");
        AuthService service = new AuthService(repository, mock(PasswordEncoder.class),
                mock(JwtService.class), properties, mock(AuditService.class));

        ApiException ex = assertThrows(ApiException.class, () -> service.register(
                new RegisterRequest("new@example.com", "Password123", "New User")));

        assertEquals(HttpStatus.FORBIDDEN, ex.getStatus());
        assertEquals("REGISTRATION_DISABLED", ex.getCode());
        verifyNoInteractions(repository);
    }
}
