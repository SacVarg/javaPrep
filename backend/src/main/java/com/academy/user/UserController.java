package com.academy.user;

import com.academy.user.UserDtos.UpdateProfileRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
@Tag(name = "Profile & Settings")
public class UserController {

    private final UserService userService;

    @GetMapping
    @Operation(summary = "Get the current profile and preparation preferences")
    public UserDto getProfile(@AuthenticationPrincipal User user) {
        return userService.getProfile(user);
    }

    @PutMapping
    @Operation(summary = "Update profile, daily goal and target interview date")
    public UserDto updateProfile(@AuthenticationPrincipal User user, @Valid @RequestBody UpdateProfileRequest request) {
        return userService.updateProfile(user, request);
    }
}
