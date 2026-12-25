package com.academy.question;

import com.academy.configuration.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Claims one persistent cleanup job with a database lease and advances it by a
 * bounded number of checkpointed batches per tick. If the process dies, the lease
 * expires and another instance/restart resumes from the last committed batch.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class QuestionCleanupJobWorker {

    private static final List<String> CANDIDATE_STATUSES = List.of(
            "QUEUED", "ANALYZING", "ANALYSIS_COMPLETED", "APPLYING", "INTERRUPTED");

    private final QuestionCleanupJobRepository jobRepository;
    private final QuestionCleanupJobProcessor processor;
    private final AppProperties properties;
    private final String instanceOwner = "cleanup-" + UUID.randomUUID().toString().substring(0, 12);

    @Scheduled(fixedDelayString = "${app.cleanup.poll-interval-ms:1000}")
    public void scheduledTick() {
        if (!properties.getCleanup().isSchedulerEnabled()) return;
        try {
            runCycle();
        } catch (Exception ex) {
            // A poll failure (for example during a short database outage) must not kill the scheduler.
            log.warn("Cleanup job polling failed ({}); will retry", ex.getClass().getSimpleName());
        }
    }

    /**
     * Runs one bounded work cycle. Public so tests can drive the worker deterministically
     * when the scheduler is disabled.
     */
    public int runCycle() {
        Instant now = Instant.now();
        int recovered = jobRepository.recoverStaleJobs(
                "Cleanup job was interrupted by a server restart or outage. Saved progress will resume from the last checkpoint.",
                now);
        if (recovered > 0) {
            log.info("Recovered {} interrupted cleanup job(s) for resume", recovered);
        }

        int processedBatches = 0;
        int maxBatches = Math.max(1, properties.getCleanup().getMaxBatchesPerTick());
        int leaseSeconds = Math.max(1, properties.getCleanup().getLeaseSeconds());
        List<QuestionCleanupJob> candidates = jobRepository.findByStatusInOrderByIdAsc(CANDIDATE_STATUSES);
        for (QuestionCleanupJob candidate : candidates) {
            if ("INTERRUPTED".equals(candidate.getStatus()) && !candidate.isAutoResume()) continue;
            Instant claimNow = Instant.now();
            int claimed = jobRepository.claim(candidate.getId(), instanceOwner,
                    claimNow.plusSeconds(leaseSeconds), claimNow);
            if (claimed == 0) continue;
            try {
                boolean hasMore = true;
                int batchesThisCycle = 0;
                while (hasMore && batchesThisCycle < maxBatches) {
                    hasMore = processor.processNextBatch(candidate.getId(), instanceOwner);
                    batchesThisCycle++;
                    processedBatches++;
                }
            } catch (Exception ex) {
                String message = ex.getMessage() == null || ex.getMessage().isBlank()
                        ? "Cleanup batch failed (" + ex.getClass().getSimpleName() + ")."
                        : ex.getMessage();
                processor.recordFailure(candidate.getId(), instanceOwner, message);
                log.warn("Cleanup job {} batch failed ({}); progress saved for resume",
                        candidate.getId(), ex.getClass().getSimpleName());
            } finally {
                jobRepository.release(candidate.getId(), instanceOwner, Instant.now());
            }
            break;
        }
        return processedBatches;
    }
}
