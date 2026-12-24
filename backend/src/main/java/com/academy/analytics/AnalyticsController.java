package com.academy.analytics;

import com.academy.analytics.AnalyticsDtos.AnalyticsResponse;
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
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
@Tag(name = "Progress Analytics")
public class AnalyticsController {

    private final AnalyticsService analyticsService;

    @GetMapping
    @Operation(summary = "Activity, subject mastery, coding, mock interview, revision and streak analytics")
    public AnalyticsResponse analytics(@AuthenticationPrincipal User user,
                                       @RequestParam(defaultValue = "30") int days) {
        return analyticsService.getAnalytics(user.getId(), days);
    }
}
