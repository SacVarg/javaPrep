package com.academy.user;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.user.AdminUserDtos.AdminUserView;
import com.academy.user.AdminUserDtos.CreateUserRequest;
import com.academy.user.AdminUserDtos.ResetPasswordRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class AdminUserService {

    private static final Pattern USERNAME_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9._-]{2,49}$");

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public AdminUserService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public List<AdminUserView> listUsers() {
        return userRepository.findAll().stream()
                .sorted((a, b) -> Long.compare(a.getId(), b.getId()))
                .map(AdminUserView::from)
                .toList();
    }

    @Transactional
    public AdminUserView createUser(Long adminId, CreateUserRequest request) {
        String username = normalizeUsername(request.username());
        if (!USERNAME_PATTERN.matcher(username).matches()) {
            throw ApiException.badRequest("INVALID_USERNAME",
                    "Username must be 3-50 characters using letters, numbers, dots, underscores or hyphens, and start with a letter or number");
        }
        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw ApiException.conflict("USERNAME_TAKEN", "A user with this username already exists");
        }
        String email = normalizeOptionalEmail(request.email());
        if (email != null && userRepository.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("EMAIL_TAKEN", "A user with this email already exists");
        }
        validatePasswordStrength(request.password());
        String displayName = request.displayName() == null || request.displayName().isBlank()
                ? username : request.displayName().trim();
        if (displayName.length() > 120) {
            throw ApiException.badRequest("INVALID_DISPLAY_NAME", "Display name must be at most 120 characters");
        }
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setDisplayName(displayName);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setRole("USER");
        user.setActive(true);
        user = userRepository.save(user);
        auditService.record(adminId, "USER_CREATED_BY_ADMIN", "USER", user.getId(), username);
        return AdminUserView.from(user);
    }

    @Transactional
    public AdminUserView setActive(Long adminId, Long userId, boolean active) {
        User user = requireUser(userId);
        if (!active && user.getId().equals(adminId)) {
            throw ApiException.badRequest("CANNOT_DEACTIVATE_SELF", "You cannot deactivate your own account");
        }
        if (!active && user.isAdmin() && activeAdminCountExcluding(userId) == 0) {
            throw ApiException.badRequest("LAST_ADMIN", "At least one active administrator account is required");
        }
        user.setActive(active);
        user = userRepository.save(user);
        auditService.record(adminId, active ? "USER_ACTIVATED" : "USER_DEACTIVATED", "USER", user.getId(),
                user.getUsername() != null ? user.getUsername() : user.getEmail());
        return AdminUserView.from(user);
    }

    @Transactional
    public AdminUserView resetPassword(Long adminId, Long userId, ResetPasswordRequest request) {
        User user = requireUser(userId);
        validatePasswordStrength(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user = userRepository.save(user);
        auditService.record(adminId, "USER_PASSWORD_RESET_BY_ADMIN", "USER", user.getId(),
                user.getUsername() != null ? user.getUsername() : user.getEmail());
        return AdminUserView.from(user);
    }

    @Transactional
    public void deleteUser(Long adminId, Long userId) {
        User user = requireUser(userId);
        if (user.getId().equals(adminId)) {
            throw ApiException.badRequest("CANNOT_DELETE_SELF", "You cannot delete your own account");
        }
        if (user.isAdmin() && user.isActive() && activeAdminCountExcluding(userId) == 0) {
            throw ApiException.badRequest("LAST_ADMIN", "At least one active administrator account is required");
        }
        String label = user.getUsername() != null ? user.getUsername() : user.getEmail();
        userRepository.delete(user);
        auditService.record(adminId, "USER_DELETED_BY_ADMIN", "USER", userId, label);
    }

    private long activeAdminCountExcluding(Long userId) {
        return userRepository.findAll().stream()
                .filter(User::isAdmin)
                .filter(User::isActive)
                .filter(u -> !u.getId().equals(userId))
                .count();
    }

    private User requireUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }

    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeOptionalEmail(String email) {
        if (email == null || email.isBlank()) return null;
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private void validatePasswordStrength(String password) {
        boolean hasLetter = password.chars().anyMatch(Character::isLetter);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw ApiException.badRequest("WEAK_PASSWORD", "Password must contain at least one letter and one number");
        }
    }
}
