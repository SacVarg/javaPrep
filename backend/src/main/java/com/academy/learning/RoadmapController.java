package com.academy.learning;

import com.academy.learning.RoadmapDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/roadmaps")
@RequiredArgsConstructor
@Tag(name = "Learning Roadmaps")
public class RoadmapController {

    private final RoadmapService roadmapService;

    @PostMapping
    @Operation(summary = "Generate a 30/45/60/90-day or custom learning roadmap")
    public ResponseEntity<RoadmapDetail> generate(@AuthenticationPrincipal User user,
                                                  @Valid @RequestBody GenerateRoadmapRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(roadmapService.generate(user.getId(), request));
    }

    @GetMapping
    @Operation(summary = "List the current user's roadmaps")
    public List<RoadmapSummary> list(@AuthenticationPrincipal User user) {
        return roadmapService.list(user.getId());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get a roadmap with its daily tasks")
    public RoadmapDetail detail(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return roadmapService.detail(user.getId(), id);
    }

    @PatchMapping("/tasks/{taskId}")
    @Operation(summary = "Mark a task complete/skipped or reschedule it to another date")
    public TaskDto updateTask(@AuthenticationPrincipal User user, @PathVariable Long taskId,
                              @RequestBody TaskUpdateRequest request) {
        return roadmapService.updateTask(user.getId(), taskId, request);
    }

    @PostMapping("/{id}/adapt")
    @Operation(summary = "Regenerate pending tasks from today, prioritising weak areas")
    public RoadmapDetail adapt(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return roadmapService.adapt(user.getId(), id);
    }
}
