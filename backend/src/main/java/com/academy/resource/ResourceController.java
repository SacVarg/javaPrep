package com.academy.resource;

import com.academy.resource.ResourceIngestionService.AdminResourceView;
import com.academy.resource.ResourceIngestionService.IngestResult;
import com.academy.resource.ResourceIngestionService.JobDetail;
import com.academy.resource.ResourceIngestionService.JobView;
import com.academy.resource.ResourceIngestionService.PublishResult;
import com.academy.resource.ResourceIngestionService.ResourceView;
import com.academy.resource.ResourceIngestionService.UpdateResourceRequest;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceIngestionService service;

    public record IngestRequest(String url, Long subjectId, String topicLabel, String sourceType, String publisher) {
    }

    @GetMapping("/api/resources")
    @Tag(name = "Learning Resources")
    @Operation(summary = "List curated and ingested learning resources")
    public List<ResourceView> list(@RequestParam(required = false) Long subjectId,
                                   @RequestParam(required = false) String sourceType,
                                   @RequestParam(required = false) String search) {
        return service.listResources(subjectId, sourceType, search);
    }

    @GetMapping("/api/resources/{id}")
    @Tag(name = "Learning Resources")
    @Operation(summary = "Get a single resource")
    public ResourceView get(@PathVariable Long id) {
        return service.getResource(id);
    }

    @PostMapping("/api/admin/resources/ingest")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Fetch an allowed public URL (SSRF-protected) and store a short summary with attribution")
    public IngestResult ingest(@AuthenticationPrincipal User admin, @RequestBody IngestRequest request) {
        return service.ingestUrl(admin.getId(), request.url(), request.subjectId(), request.topicLabel(),
                request.sourceType(), request.publisher());
    }

    @GetMapping("/api/admin/resources/jobs")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Recent resource ingestion jobs")
    public List<JobView> jobs() {
        return service.recentJobs();
    }

    @GetMapping("/api/admin/resources/jobs/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Get an ingestion job with extracted content and generated draft questions")
    public JobDetail jobDetail(@PathVariable Long id) {
        return service.jobDetail(id);
    }

    @PostMapping("/api/admin/resources/jobs/{id}/retry")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Retry a failed fetch or retry question generation from saved content")
    public IngestResult retry(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.retryJob(admin.getId(), id);
    }

    @PostMapping("/api/admin/resources/jobs/{id}/publish")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Approve the extracted resource and publish generated draft questions")
    public PublishResult publishJob(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.publishJob(admin.getId(), id);
    }

    @DeleteMapping("/api/admin/resources/jobs/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Delete an ingestion job together with its imported resource and generated questions")
    public void deleteJob(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        service.deleteJob(admin.getId(), id);
    }

    @PutMapping("/api/admin/resources/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Edit imported resource metadata or extracted content before publishing")
    public AdminResourceView updateResource(@AuthenticationPrincipal User admin, @PathVariable Long id,
                                            @RequestBody UpdateResourceRequest request) {
        return service.updateResource(admin.getId(), id, request);
    }

    @PostMapping("/api/admin/resources/{id}/publish")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Approve and publish an imported resource and its draft questions")
    public PublishResult publishResource(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.publishResource(admin.getId(), id);
    }

    @DeleteMapping("/api/admin/resources/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Delete an imported resource and its generated draft questions")
    public void deleteResource(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        service.deleteResource(admin.getId(), id);
    }

    @PostMapping("/api/admin/resources")
    @PreAuthorize("hasRole('ADMIN')")
    @Tag(name = "Admin - Resource Ingestion")
    @Operation(summary = "Create a curated resource entry manually (URL, title and summary; no fetching)")
    public ResponseEntity<ResourceView> createManual(@AuthenticationPrincipal User admin,
                                                     @RequestBody Map<String, Object> body) {
        Long subjectId = body.get("subjectId") instanceof Number n ? n.longValue() : null;
        String sourceType = body.get("sourceType") instanceof String s ? s : null;
        ResourceView view = service.createManual(admin.getId(), str(body.get("url")), str(body.get("title")),
                str(body.get("publisher")), str(body.get("author")), str(body.get("publicationDate")),
                subjectId, str(body.get("topicLabel")), str(body.get("summary")), str(body.get("attribution")),
                sourceType);
        return ResponseEntity.status(HttpStatus.CREATED).body(view);
    }

    private String str(Object value) {
        return value == null ? null : value.toString();
    }
}
