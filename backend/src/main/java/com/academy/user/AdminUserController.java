package com.academy.user;

import com.academy.user.AdminUserDtos.AdminUserView;
import com.academy.user.AdminUserDtos.CreateUserRequest;
import com.academy.user.AdminUserDtos.ResetPasswordRequest;
import com.academy.user.AdminUserDtos.UpdateActiveRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - User Management")
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    @Operation(summary = "List all accounts with role and active status")
    public List<AdminUserView> list() {
        return adminUserService.listUsers();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a normal user account with username and password")
    public AdminUserView create(@AuthenticationPrincipal User admin, @Valid @RequestBody CreateUserRequest request) {
        return adminUserService.createUser(admin.getId(), request);
    }

    @PatchMapping("/{id}/active")
    @Operation(summary = "Activate or deactivate an account")
    public AdminUserView setActive(@AuthenticationPrincipal User admin, @PathVariable Long id,
                                   @Valid @RequestBody UpdateActiveRequest request) {
        return adminUserService.setActive(admin.getId(), id, request.active());
    }

    @PostMapping("/{id}/reset-password")
    @Operation(summary = "Reset an account password without the old password")
    public AdminUserView resetPassword(@AuthenticationPrincipal User admin, @PathVariable Long id,
                                       @Valid @RequestBody ResetPasswordRequest request) {
        return adminUserService.resetPassword(admin.getId(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete an account and its personal data")
    public void delete(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        adminUserService.deleteUser(admin.getId(), id);
    }
}
