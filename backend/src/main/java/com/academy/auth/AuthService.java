package com.academy.auth;

import com.academy.auth.AuthDtos.AuthResponse;
import com.academy.auth.AuthDtos.ChangePasswordRequest;
import com.academy.auth.AuthDtos.LoginRequest;
import com.academy.auth.AuthDtos.RegisterRequest;
import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.configuration.AppProperties;
import com.academy.user.User;
import com.academy.user.UserDto;
import com.academy.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties properties;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository, PasswordEncoder passwordEncoder, JwtService jwtService,
                       AppProperties properties, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (!properties.getRegistration().isEnabled()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "REGISTRATION_DISABLED",
                    "New registrations are disabled. Ask the administrator for an account.");
        }
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "An account with this email already exists");
        }
        validatePasswordStrength(request.password());
        User user = new User();
        user.setEmail(email);
        user.setDisplayName(request.displayName().trim());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        boolean isAdmin = properties.getAdminEmail() != null && !properties.getAdminEmail().isBlank()
                && properties.getAdminEmail().trim().equalsIgnoreCase(email);
        user.setRole(isAdmin ? "ADMIN" : "USER");
        user.setActive(true);
        User saved = userRepository.save(user);
        auditService.record(saved.getId(), "USER_REGISTERED", "USER", saved.getId(), saved.getEmail());
        return response(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String identifier = normalizeIdentifier(request.email());
        Optional<User> found = userRepository.findByEmailIgnoreCase(identifier);
        if (found.isEmpty()) {
            found = userRepository.findByUsernameIgnoreCase(identifier);
        }
        User user = found.orElseThrow(this::invalidCredentials);
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw invalidCredentials();
        }
        if (!user.isActive()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_DISABLED",
                    "This account has been deactivated. Contact an administrator.");
        }
        auditService.record(user.getId(), "USER_LOGIN", "USER", user.getId(), null);
        return response(user);
    }

    @Transactional(readOnly = true)
    public UserDto me(User user) {
        return UserDto.from(user);
    }

    @Transactional
    public void changePassword(User principal, ChangePasswordRequest request) {
        User user = userRepository.findById(principal.getId()).orElseThrow(() -> ApiException.notFound("User"));
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("PASSWORD_REUSED", "New password must be different from the current password");
        }
        validatePasswordStrength(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        auditService.record(user.getId(), "PASSWORD_CHANGED", "USER", user.getId(), null);
    }

    private AuthResponse response(User user) {
        JwtService.IssuedToken issued = jwtService.issue(user);
        return new AuthResponse(issued.token(), "Bearer", issued.expiresAt(), UserDto.from(user));
    }

    private ApiException invalidCredentials() {
        return new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "Invalid credentials");
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeIdentifier(String identifier) {
        return identifier == null ? "" : identifier.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePasswordStrength(String password) {
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Password must contain at least one letter and one number");
        }
    }
}
