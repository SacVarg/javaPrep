package com.academy.question;

import com.academy.common.ApiException;
import com.academy.question.QuestionCleanupDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Admin-only deterministic question-bank cleanup. Analysis/apply run as persistent
 * background jobs; previews never mutate data, confirm archives duplicates
 * (recoverable) and updates confident categories with full audit history.
 */
@RestController
@RequestMapping("/api/admin/question-bank/cleanup")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - Question Bank Cleanup")
public class QuestionCleanupController {

    private final QuestionCleanupService service;
    private final QuestionCleanupJobRepository jobRepository;

    @PostMapping("/jobs")
    @Operation(summary = "Start (or return the active) persistent cleanup analysis job immediately")
    public ResponseEntity<CleanupJobView> startJob(@AuthenticationPrincipal User admin,
                                                   @RequestBody(required = false) StartCleanupJobRequest request) {
        boolean refresh = request != null && Boolean.TRUE.equals(request.refresh());
        return ResponseEntity.accepted().body(service.startJob(admin.getId(), refresh));
    }

    @GetMapping("/jobs")
    @Operation(summary = "List recent persistent cleanup jobs with progress and results")
    public List<CleanupJobView> listJobs(@RequestParam(defaultValue = "20") int limit) {
        return service.listJobs(limit);
    }

    @GetMapping("/jobs/latest")
    @Operation(summary = "Return the latest cleanup job so browser refresh restores progress/results")
    public ResponseEntity<CleanupJobView> latestJob() {
        CleanupJobView latest = service.latestJob();
        return latest == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(latest);
    }

    @GetMapping("/jobs/{id}")
    @Operation(summary = "Get one cleanup job's status, checkpoints, progress, error and plan")
    public CleanupJobView job(@PathVariable Long id) {
        return service.getJob(id);
    }

    @PostMapping("/jobs/{id}/resume")
    @Operation(summary = "Resume an interrupted/failed cleanup job from its last committed batch")
    public ResponseEntity<CleanupJobView> resume(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return ResponseEntity.accepted().body(service.resumeJob(admin.getId(), id));
    }

    @PostMapping("/jobs/{id}/apply")
    @Operation(summary = "Confirm a ready cleanup job: apply archived duplicates and category corrections in batches")
    public ResponseEntity<CleanupJobView> applyJob(@AuthenticationPrincipal User admin, @PathVariable Long id,
                                                   @RequestBody(required = false) ApplyCleanupRequest request) {
        String fingerprint = request == null ? null : request.fingerprint();
        return ResponseEntity.accepted().body(service.applyJob(admin.getId(), id, fingerprint));
    }

    @GetMapping("/preview")
    @Operation(summary = "Return the latest persisted analysis preview without running analysis synchronously")
    public CleanupPreview preview() {
        return service.latestPreview();
    }

    @PostMapping("/apply")
    @Operation(summary = "Legacy confirm alias: confirm the latest ready cleanup job using its fingerprint")
    public ResponseEntity<CleanupJobView> apply(@AuthenticationPrincipal User admin,
                                                @RequestBody(required = false) ApplyCleanupRequest request) {
        QuestionCleanupJob latest = jobRepository.findTopByOrderByIdDesc()
                .orElseThrow(() -> ApiException.conflict("CLEANUP_ANALYSIS_REQUIRED",
                        "Start a cleanup analysis job first, then confirm it after it reaches Ready to apply."));
        String fingerprint = request == null ? null : request.fingerprint();
        return ResponseEntity.accepted().body(service.applyJob(admin.getId(), latest.getId(), fingerprint));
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
