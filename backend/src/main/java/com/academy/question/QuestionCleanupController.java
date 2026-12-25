package com.academy.question;

import com.academy.question.QuestionCleanupDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin-only deterministic question-bank cleanup. Preview never mutates data;
 * confirm archives duplicates (recoverable) and updates confident categories.
 */
@RestController
@RequestMapping("/api/admin/question-bank/cleanup")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - Question Bank Cleanup")
public class QuestionCleanupController {

    private final QuestionCleanupService service;

    @GetMapping("/preview")
    @Operation(summary = "Analyze the question bank and return a read-only cleanup preview")
    public CleanupPreview preview() {
        return service.preview();
    }

    @PostMapping("/apply")
    @Operation(summary = "Confirm cleanup: archive duplicates, update confident categories and log every change")
    public CleanupApplyResult apply(@AuthenticationPrincipal User admin,
                                    @RequestBody(required = false) ApplyCleanupRequest request) {
        return service.apply(admin.getId(), request == null ? null : request.fingerprint());
    }

    @GetMapping("/runs")
    @Operation(summary = "List applied cleanup runs with their archived questions and category changes")
    public List<CleanupRunView> runs() {
        return service.listRuns();
    }

    @GetMapping("/archived")
    @Operation(summary = "List archived questions that can be restored")
    public List<ArchivedQuestion> archived() {
        return service.listArchived();
    }

    @PostMapping("/archived/{id}/restore")
    @Operation(summary = "Restore an archived question to the active learning bank")
    public RestoreResult restore(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.restore(admin.getId(), id);
    }

    @PostMapping("/runs/{id}/reverse")
    @Operation(summary = "Reverse a cleanup run: restore archived questions and revert category changes")
    public ReverseResult reverse(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.reverse(admin.getId(), id);
    }

    @GetMapping("/audit")
    @Operation(summary = "Audit history for cleanup and restore actions")
    public List<AuditEntryView> audit(@RequestParam(defaultValue = "100") int limit) {
        return service.auditHistory(limit);
    }
}
