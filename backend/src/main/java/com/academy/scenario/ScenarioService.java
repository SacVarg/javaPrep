package com.academy.scenario;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
import com.academy.common.PageResponse;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import com.academy.learning.ProgressDto;
import com.academy.learning.ProgressService;
import com.academy.learning.UserProgress;
import com.academy.learning.UserProgressRepository;
import com.academy.user.BookmarkRepository;
import com.academy.user.PersonalNoteRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

@Service
public class ScenarioService {

    public record Summary(Long id, String slug, String title, String category, Difficulty difficulty, String summary,
                          List<String> tags, ProgressStatus status, boolean bookmarked) {
    }

    public record Detail(
            Long id, String slug, String title, String category, Difficulty difficulty, String summary,
            String problemDescription, List<String> symptoms, List<String> questionsToAsk, String investigationApproach,
            List<String> tools, List<String> rootCauses, List<String> troubleshootingSteps, String resolution,
            String prevention, String interviewAnswer, List<String> tags, ProgressDto progress, boolean bookmarked,
            String note
    ) {
    }

    private final ProductionScenarioRepository repository;
    private final UserProgressRepository progressRepository;
    private final ProgressService progressService;
    private final BookmarkRepository bookmarkRepository;
    private final PersonalNoteRepository noteRepository;
    private final JsonUtils json;

    public ScenarioService(ProductionScenarioRepository repository, UserProgressRepository progressRepository,
                           ProgressService progressService, BookmarkRepository bookmarkRepository,
                           PersonalNoteRepository noteRepository, JsonUtils json) {
        this.repository = repository;
        this.progressRepository = progressRepository;
        this.progressService = progressService;
        this.bookmarkRepository = bookmarkRepository;
        this.noteRepository = noteRepository;
        this.json = json;
    }

    @Transactional(readOnly = true)
    public PageResponse<Summary> list(Long userId, String category, Difficulty difficulty, String search,
                                      String statusFilter, int page, int size) {
        Map<Long, ProgressStatus> progress = new HashMap<>();
        for (UserProgress p : progressRepository.findByUserIdAndEntityType(userId, EntityType.SCENARIO)) {
            progress.put(p.getEntityId(), p.getStatus());
        }
        Set<Long> bookmarks = new HashSet<>();
        bookmarkRepository.findByUserIdAndEntityTypeOrderByCreatedAtDesc(userId, EntityType.SCENARIO)
                .forEach(b -> bookmarks.add(b.getEntityId()));
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String desired = statusFilter == null ? "" : statusFilter.trim().toUpperCase(Locale.ROOT);
        List<Summary> all = repository.findAll(org.springframework.data.domain.Sort.by("sortOrder").ascending()).stream()
                .filter(s -> {
                    ProgressStatus ps = progress.getOrDefault(s.getId(), ProgressStatus.NOT_STARTED);
                    if (category != null && !category.isBlank() && !s.getCategory().equalsIgnoreCase(category)) return false;
                    if (difficulty != null && s.getDifficulty() != difficulty) return false;
                    if (!desired.isEmpty() && ps.name() != desired) return false;
                    return needle.isEmpty() || s.getTitle().toLowerCase(Locale.ROOT).contains(needle)
                            || (s.getSummary() != null && s.getSummary().toLowerCase(Locale.ROOT).contains(needle))
                            || (s.getTags() != null && s.getTags().toLowerCase(Locale.ROOT).contains(needle));
                })
                .map(s -> new Summary(s.getId(), s.getSlug(), s.getTitle(), s.getCategory(), s.getDifficulty(),
                        s.getSummary(), json.stringList(s.getTags()),
                        progress.getOrDefault(s.getId(), ProgressStatus.NOT_STARTED), bookmarks.contains(s.getId())))
                .toList();
        return PageResponse.slice(all, page, size);
    }

    @Transactional(readOnly = true)
    public Detail get(Long userId, String slug) {
        ProductionScenario s = repository.findBySlug(slug).orElseThrow(() -> ApiException.notFound("Scenario"));
        ProgressDto progress = progressService.getProgress(userId, EntityType.SCENARIO, s.getId());
        boolean bookmarked = bookmarkRepository.existsByUserIdAndEntityTypeAndEntityId(userId, EntityType.SCENARIO, s.getId());
        String note = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, EntityType.SCENARIO, s.getId())
                .map(n -> n.getContent()).orElse(null);
        return new Detail(s.getId(), s.getSlug(), s.getTitle(), s.getCategory(), s.getDifficulty(), s.getSummary(),
                s.getProblemDescription(), list(s.getSymptomsJson()), list(s.getQuestionsToAskJson()),
                s.getInvestigationApproach(), list(s.getToolsJson()), list(s.getRootCausesJson()),
                list(s.getTroubleshootingStepsJson()), s.getResolution(), s.getPrevention(), s.getInterviewAnswer(),
                json.stringList(s.getTags()), progress, bookmarked, note);
    }

    private List<String> list(String value) {
        return json.read(value, new TypeReference<List<String>>() {}, List.of());
    }
}
