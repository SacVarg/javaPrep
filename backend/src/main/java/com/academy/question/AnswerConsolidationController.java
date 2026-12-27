package com.academy.question;

import com.academy.question.AnswerConsolidationDtos.*;
import com.academy.question.QuestionCleanupDtos.AuditEntryView;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin-only preview/apply/rollback for consolidating duplicate answer sections.
 * Applying always snapshots the original sections first, so it is reversible.
 */
@RestController
@RequestMapping("/api/admin/question-bank/answer-consolidation")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - Answer Consolidation")
public class AnswerConsolidationController {

    private final AnswerConsolidationService service;

    @GetMapping("/preview")
    @Operation(summary = "Preview duplicate answer-section consolidation without changing anything")
    public AnswerConsolidationPreview preview() {
        return service.preview();
    }

    @PostMapping("/apply")
    @Operation(summary = "Apply the reviewed preview; original sections are preserved for rollback")
    public AnswerConsolidationApplyResult apply(@AuthenticationPrincipal User admin,
                                                @RequestBody(required = false) ApplyAnswerConsolidationRequest request) {
        return service.apply(admin.getId(), request == null ? null : request.fingerprint());
    }

    @GetMapping("/runs")
    @Operation(summary = "List applied answer-consolidation runs with preserved originals")
    public List<AnswerConsolidationRunView> runs(@RequestParam(defaultValue = "20") int limit) {
        return service.listRuns(limit);
    }

    @GetMapping("/runs/{id}")
    @Operation(summary = "Get one answer-consolidation run with original and consolidated sections")
    public AnswerConsolidationRunView run(@PathVariable Long id) {
        return service.getRun(id);
    }

    @PostMapping("/runs/{id}/rollback")
    @Operation(summary = "Roll back an applied run, restoring every preserved original section")
    public AnswerConsolidationRollbackResult rollback(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.rollback(admin.getId(), id);
    }

    @GetMapping("/audit")
    @Operation(summary = "Audit history for answer consolidation apply/rollback actions")
    public List<AuditEntryView> audit(@RequestParam(defaultValue = "100") int limit) {
        return service.auditHistory(limit);
    }
}
