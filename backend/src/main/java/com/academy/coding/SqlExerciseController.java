package com.academy.coding;

import com.academy.coding.CodingDtos.SqlExerciseDetail;
import com.academy.coding.CodingDtos.SqlExerciseSummary;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/sql-exercises")
@RequiredArgsConstructor
@Tag(name = "SQL Practice")
public class SqlExerciseController {

    private final CodingService codingService;

    @GetMapping
    @Operation(summary = "List hands-on SQL exercises")
    public List<SqlExerciseSummary> list(@AuthenticationPrincipal User user) {
        return codingService.listSqlExercises(user.getId());
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Get a SQL exercise with schema, sample data, hint, solution and explanation")
    public SqlExerciseDetail detail(@AuthenticationPrincipal User user, @PathVariable String slug) {
        return codingService.getSqlExercise(user.getId(), slug);
    }
}
