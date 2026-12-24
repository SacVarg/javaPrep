package com.academy.user;

import com.academy.common.ApiException;
import com.academy.common.AuditService;
import com.academy.user.UserDtos.UpdateProfileRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final AuditService auditService;

    public UserService(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public UserDto getProfile(User principal) {
        return UserDto.from(requireUser(principal.getId()));
    }

    @Transactional
    public UserDto updateProfile(User principal, UpdateProfileRequest request) {
        User user = requireUser(principal.getId());
        if (request.targetInterviewDate() != null && request.targetInterviewDate().isBefore(LocalDate.now())) {
            throw ApiException.badRequest("INVALID_TARGET_DATE", "Target interview date cannot be in the past");
        }
        user.setDisplayName(request.displayName().trim());
        String targetRole = request.targetRole() == null ? null : request.targetRole().trim();
        user.setTargetRole(targetRole == null || targetRole.isEmpty() ? null : targetRole);
        user.setExperienceYears(request.experienceYears());
        user.setDailyGoalMinutes(request.dailyGoalMinutes());
        user.setTargetInterviewDate(request.targetInterviewDate());
        User saved = userRepository.save(user);
        auditService.record(saved.getId(), "PROFILE_UPDATED", "USER", saved.getId(), null);
        return UserDto.from(saved);
    }

    private User requireUser(Long id) {
        return userRepository.findById(id).orElseThrow(() -> ApiException.notFound("User"));
    }
}
