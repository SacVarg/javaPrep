package com.academy.systemdesign;

import com.academy.common.ApiException;
import com.academy.common.JsonUtils;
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
public class SystemDesignService {

    public record Summary(Long id, String slug, String title, String category, Difficulty difficulty, String summary,
                          List<String> patterns, ProgressStatus status, boolean bookmarked) {
    }

    public record Detail(
            Long id, String slug, String title, String category, Difficulty difficulty, String summary,
            List<String> requirements, List<String> nonFunctionalRequirements, String capacityEstimation,
            String architectureDiagram, String apiDesign, String databaseDesign, String components, String dataFlow,
            String scalingStrategy, String failureHandling, String security, String bottlenecks, String tradeOffs,
            List<String> patterns, String javaImplementation, ProgressDto progress, boolean bookmarked, String note
    ) {
    }

    private final SystemDesignProblemRepository repository;
    private final UserProgressRepository progressRepository;
    private final ProgressService progressService;
    private final BookmarkRepository bookmarkRepository;
    private final PersonalNoteRepository noteRepository;
    private final JsonUtils json;

    public SystemDesignService(SystemDesignProblemRepository repository, UserProgressRepository progressRepository,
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
    public List<Summary> list(Long userId, String category, Difficulty difficulty, String search, String statusFilter) {
        Map<Long, ProgressStatus> progress = new HashMap<>();
        for (UserProgress p : progressRepository.findByUserIdAndEntityType(userId, EntityType.SYSTEM_DESIGN)) {
            progress.put(p.getEntityId(), p.getStatus());
        }
        Set<Long> bookmarks = new HashSet<>();
        bookmarkRepository.findByUserIdAndEntityTypeOrderByCreatedAtDesc(userId, EntityType.SYSTEM_DESIGN)
                .forEach(b -> bookmarks.add(b.getEntityId()));
        String needle = search == null ? "" : search.trim().toLowerCase(Locale.ROOT);
        String desired = statusFilter == null ? "" : statusFilter.trim().toUpperCase(Locale.ROOT);

        return repository.findAllByOrderBySortOrderAsc().stream().filter(p -> {
            ProgressStatus ps = progress.getOrDefault(p.getId(), ProgressStatus.NOT_STARTED);
            if (category != null && !category.isBlank() && !p.getCategory().equalsIgnoreCase(category)) return false;
            if (difficulty != null && p.getDifficulty() != difficulty) return false;
            if (!desired.isEmpty() && ps.name() != desired) return false;
            if (!needle.isEmpty() && !(p.getTitle().toLowerCase(Locale.ROOT).contains(needle)
                    || (p.getSummary() != null && p.getSummary().toLowerCase(Locale.ROOT).contains(needle))
                    || p.getPatternsJson() != null && p.getPatternsJson().toLowerCase(Locale.ROOT).contains(needle))) return false;
            return true;
        }).map(p -> new Summary(p.getId(), p.getSlug(), p.getTitle(), p.getCategory(), p.getDifficulty(), p.getSummary(),
                json.stringList(p.getPatternsJson()), progress.getOrDefault(p.getId(), ProgressStatus.NOT_STARTED),
                bookmarks.contains(p.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(Long userId, String slug) {
        SystemDesignProblem p = repository.findBySlug(slug).orElseThrow(() -> ApiException.notFound("System design problem"));
        ProgressDto progress = progressService.getProgress(userId, EntityType.SYSTEM_DESIGN, p.getId());
        boolean bookmarked = bookmarkRepository.existsByUserIdAndEntityTypeAndEntityId(userId, EntityType.SYSTEM_DESIGN, p.getId());
        String note = noteRepository.findByUserIdAndEntityTypeAndEntityId(userId, EntityType.SYSTEM_DESIGN, p.getId())
                .map(n -> n.getContent()).orElse(null);
        return new Detail(p.getId(), p.getSlug(), p.getTitle(), p.getCategory(), p.getDifficulty(), p.getSummary(),
                json.read(p.getRequirementsJson(), new TypeReference<List<String>>() {}, List.of()),
                json.read(p.getNonFunctionalRequirementsJson(), new TypeReference<List<String>>() {}, List.of()),
                p.getCapacityEstimation(), p.getArchitectureDiagram(), p.getApiDesign(), p.getDatabaseDesign(),
                p.getComponents(), p.getDataFlow(), p.getScalingStrategy(), p.getFailureHandling(), p.getSecurity(),
                p.getBottlenecks(), p.getTradeOffs(), json.stringList(p.getPatternsJson()), p.getJavaImplementation(),
                progress, bookmarked, note);
    }

    @Transactional(readOnly = true)
    public SystemDesignProblem require(Long id) {
        return repository.findById(id).orElseThrow(() -> ApiException.notFound("System design problem"));
    }
}
