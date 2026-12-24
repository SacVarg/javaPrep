package com.academy.search;

import com.academy.common.PageResponse;
import com.academy.search.SearchService.SearchResult;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/search")
@RequiredArgsConstructor
@Tag(name = "Global Search")
public class SearchController {

    private final SearchService searchService;

    @GetMapping
    @Operation(summary = "Search questions, coding problems, system design, scenarios, resources, topics and bookmarks")
    public PageResponse<SearchResult> search(@AuthenticationPrincipal User user,
                                             @RequestParam String q,
                                             @RequestParam(required = false, defaultValue = "ALL") String type,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "20") int size) {
        return searchService.search(user.getId(), q, type, page, size);
    }
}
