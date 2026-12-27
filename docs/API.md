# API Reference

Base URL locally: `http://localhost:8080`. All API routes are under `/api`. OpenAPI/Swagger UI is available at `/swagger-ui.html` and `/v3/api-docs`.

## Conventions

- **Auth:** `Authorization: Bearer <jwt>` for every endpoint except `/api/auth/login` (and `/api/auth/register`, which returns 403 `REGISTRATION_DISABLED` by default), `/api/health`, `/actuator/health*` and Swagger paths.
- **Content type:** `application/json` (UTF-8).
- **Errors:** consistent envelope; HTTP status matches `status`:

```json
{
  "timestamp": "2026-12-23T18:40:00Z",
  "status": 409,
  "error": "Conflict",
  "code": "EMAIL_TAKEN",
  "message": "An account with this email already exists",
  "path": "/api/auth/register"
}
```

Validation failures return 400 with `code: "VALIDATION_ERROR"` and field details. Error responses never include stack traces.

- **Pagination:** page endpoints return `PageResponse<T>`:

```json
{ "content": [], "page": 0, "size": 20, "totalElements": 0, "totalPages": 0, "first": true, "last": true }
```

- **Auth response** (login returns 200; the opt-in registration endpoint returns 201 only when explicitly enabled):

```json
{
  "token": "<jwt>",
  "tokenType": "Bearer",
  "expiresAt": "2026-12-24T18:40:00Z",
  "user": { "id": 1, "email": "you@example.com", "displayName": "Ada", "role": "USER", "dailyGoalMinutes": 30 }
}
```

Password rules: 8–72 characters, at least one letter and one number.

## Auth — `/api/auth`

| Method | Path | Description |
| --- | --- | --- |
| POST | `/register` | Disabled by default: returns 403 `REGISTRATION_DISABLED`. If explicitly enabled with `APP_REGISTRATION_ENABLED=true`, body `{email, password, displayName}` → 201 auth response; 409 `EMAIL_TAKEN`. Rate-limited. Admin-created accounts use the admin user-management endpoints instead. |
| POST | `/login` | Body `{email, password}` where `email` accepts either an email address or an admin-created username → 200 auth response. 401 `INVALID_CREDENTIALS`; 403 `ACCOUNT_DISABLED`. Rate-limited. |
| GET | `/me` | Current user profile. |
| POST | `/change-password` | Body `{currentPassword, newPassword}` → 204. |

## Profile, bookmarks, notes

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/me` | Profile and preparation goals. |
| PUT | `/api/me` | Body `{displayName?, targetRole?, experienceYears?, dailyGoalMinutes, targetInterviewDate?}` → updated profile. |
| GET | `/api/bookmarks` | Query `entityType?, search?, page=0, size=20` → paged `BookmarkItem`. |
| POST | `/api/bookmarks` | Body `{entityType, entityId}` → 201 `BookmarkItem`. Idempotent. |
| DELETE | `/api/bookmarks/{entityType}/{entityId}` | 204. |
| GET | `/api/notes` | Query `search?, page=0, size=20` → paged `NoteItem`. |
| PUT | `/api/notes` | Body `{entityType, entityId, content}`. Blank content deletes the note and returns 204. |
| DELETE | `/api/notes/{entityType}/{entityId}` | 204. |

`entityType` values: `QUESTION`, `CODING_PROBLEM`, `SYSTEM_DESIGN`, `SCENARIO`, `RESOURCE`, `SQL_EXERCISE`.

## Curriculum and questions

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/subjects` | Subjects with topic/question/attempted/mastered counts. |
| GET | `/api/subjects/{slug}` | Subject summary + topic hierarchy with subtopics and progress counts. |
| GET | `/api/questions` | Query `subject, topicId, subtopicId, difficulty, experienceLevel, type, status, bookmarked, search, page=0, size=20, sort=order|difficulty|recent` → paged `QuestionSummary`. |
| GET | `/api/questions/{idOrSlug}` | Full `QuestionDetail`: three answer formats, practical example, code example, mistakes, expectations, follow-ups, related, references, progress, bookmark, note. |
| GET | `/api/questions/{idOrSlug}/adjacent` | Previous/next question IDs and slugs. |
| POST | `/api/questions/{idOrSlug}/attempt` | Body `{rating: 1-5, confidence?: 1-5, answerText?, timeSpentSeconds?}` → updated `ProgressDto`; updates SM-2 schedule. |
| PUT | `/api/questions/{idOrSlug}/progress` | Body `{status, confidence?}` → `ProgressDto`. |

Filters: `difficulty` = `EASY|MEDIUM|HARD|EXPERT`; `experienceLevel` = `JUNIOR|MID|SENIOR|LEAD|ARCHITECT`; `type` = `CONCEPTUAL|SCENARIO|CODING|ARCHITECTURE|TROUBLESHOOTING`; `status` = `NOT_STARTED|LEARNING|NEEDS_REVISION|MASTERED`.

`ProgressDto`:

```json
{
  "entityType": "QUESTION", "entityId": 12, "status": "MASTERED", "confidence": 4,
  "attemptsCount": 1, "correctCount": 1, "lastReviewedAt": "2026-12-23T18:40:00Z",
  "nextReviewAt": "2026-12-24T18:40:00Z", "intervalDays": 1, "easeFactor": 2.6, "repetitions": 1
}
```

## Coding and SQL

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/coding/problems` | Query `difficulty?, topic?, status?, page, size` → paged summaries. |
| GET | `/api/coding/topics` | Distinct coding topics. |
| GET | `/api/coding/problems/{slug}` | Detail; query `includeSolution=true` reveals `javaSolution`/`optimizedSolution` (hidden/null otherwise). |
| POST | `/api/coding/problems/{slug}/attempts` | Body `{code, selfReportedPassed?, notes?, timeSpentSeconds?}` → `{attemptId, progress}`. Records a self-assessed attempt; it does not execute code. |
| POST | `/api/coding/problems/{slug}/run` | Body `{code, stdin?, expectedOutput?}` (`code` max 20,000 chars, `stdin` max 20,000 chars) → `{status, language, executed, compilerOutput, durationMs, passedCount, totalCount, allPassed, timedOut, cases[], message}`. With neither `stdin` nor `expectedOutput`, runs the learner's Java against every seeded sample test case through the shared isolated sandbox runner (never in-process); the server appends a hidden per-problem harness to invoke the skeleton's method. Each `cases[]` item has `{index, input, expectedOutput, actualOutput, stderr, compilerOutput, exitCode, durationMs, timedOut, passed, skipped, message}`; compile failures mark later cases `skipped=true` and timeouts stop further cases. When `stdin` and/or `expectedOutput` is supplied, runs one custom-input attempt (`cases` has one item carrying stdout/stderr/compiler output/exit code/timing); a non-empty `expectedOutput` is compared with actual stdout and sets Passed/Failed, while a blank/missing expected output skips comparison. Passing does not automatically record a mastery attempt. When the runner is disabled/unreachable, HTTP 200 returns `status: "UNAVAILABLE"`, `executed:false`, `cases:[]` and an explanatory `message`. |
| GET | `/api/sql-exercises` | List SQL exercises with progress status. |
| GET | `/api/sql-exercises/{slug}` | Detail with schema, sample data, expected result, hint, solution and explanation. SQL execution is **browser-only**: the frontend runs the query in a fresh in-memory PGlite database loaded with this exercise's sample schema/data, compares results with `expectedResult`, and never sends production database credentials or executes user SQL on the backend. |

## System design and production scenarios

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/system-design` | Query `category=HLD|LLD, difficulty?, search?, status?` → list. |
| GET | `/api/system-design/{slug}` | Full design detail with progress, bookmark and note. |
| GET | `/api/scenarios` | Query `category?, difficulty?, search?, status?, page=0, size=12` → paged summaries. |
| GET | `/api/scenarios/{slug}` | Full scenario detail (symptoms, investigation, tools, root causes, steps, resolution, prevention, interview answer). |

## Generic progress — `/api/progress`

| Method | Path | Description |
| --- | --- | --- |
| PUT | `/api/progress` | Body `{entityType, entityId, status, confidence?}` for any supported entity type (e.g. coding problem, SQL exercise, system design, scenario). |

## Revision engine — `/api/revision`

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/revision/due` | Query `limit=50` → due items with question info, status, overdue flag. |
| POST | `/api/revision/{questionId}/review` | Body `{rating: 1-5, confidence?: 1-5, answerText?, timeSpentSeconds?}` → updated `ProgressDto`. |
| GET | `/api/revision/upcoming` | Query `days=7` → array `{date, count, items}`. |
| GET | `/api/revision/stats` | `{dueNow, overdue, dueToday, tracked, mastered, needsRevision, learning, reviewedLast7Days}`. |

## Study roadmaps — `/api/roadmaps`

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/roadmaps` | Body `{name?, pathType, goalType, startDate?, targetDate?, dailyMinutes?}` → 201 `RoadmapDetail`. |
| GET | `/api/roadmaps` | List summaries with progress percent and current day. |
| GET | `/api/roadmaps/{id}` | `{summary, tasks}`. |
| PATCH | `/api/roadmaps/tasks/{taskId}` | Body `{status?, scheduledDate?}` → updated task. |
| POST | `/api/roadmaps/{id}/adapt` | Rebalances unfinished tasks to current progress → `RoadmapDetail`. |

`pathType`: `THIRTY_DAY|FORTY_FIVE_DAY|SIXTY_DAY|NINETY_DAY|CUSTOM`; `goalType`: `JAVA|SPRING_BOOT|SENIOR_BACKEND|FULL_INTERVIEW`; `dailyMinutes`: 20–240. `taskStatus`: `PENDING|IN_PROGRESS|COMPLETED|SKIPPED`.

## Mock interviews — `/api/mock-interviews`

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/mock-interviews` | Body `{mode, evaluator?: RULE_BASED|AI, questionCount?: 3-10}` → 201 `MockInterviewDetail`. AI requires configured provider (409 `AI_NOT_CONFIGURED`, 429 `AI_LIMIT_REACHED`). |
| GET | `/api/mock-interviews` | List user's sessions. |
| GET | `/api/mock-interviews/{id}` | Session detail including current question and answers. |
| POST | `/api/mock-interviews/{id}/questions/{mockQuestionId}/answer` | Body `{answerText}` → `{answer, nextQuestion, completed, totalScore, summary}`. Rubric: technical accuracy, depth, practical experience, problem solving, communication (0–100 overall). |
| POST | `/api/mock-interviews/{id}/finish` | Finish early → detail. |

`mode`: `CORE_JAVA`, `ADVANCED_JAVA`, `SPRING_BOOT`, `SPRING_SECURITY`, `MICROSERVICES`, `DATABASE_SQL`, `KAFKA`, `CODING`, `SYSTEM_DESIGN`, `AWS_DEVOPS`, `AI_ENGINEERING`, `SENIOR_BACKEND`, `FULL_TECHNICAL`.

Rule-based feedback is explicitly labeled “Rule-based evaluation (heuristic, not AI)”. AI evaluation returns 409/429/502 rather than faking a score.

## Resources

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/resources` | Public to authenticated users. Query `subjectId?, sourceType?, search?` → list. |
| GET | `/api/resources/{id}` | Single resource. |
| POST | `/api/admin/resources/ingest` | **ADMIN.** Body `{url, subjectId?, topicLabel?, sourceType?, publisher?}`. SSRF-safe synchronous fetch that extracts existing Q&A pairs from common page layouts, classifies subject/topic, deduplicates against the question bank, and saves a `DRAFT` resource plus `DRAFT` questions (original source URL preserved in references). Returns `{jobId, status, duplicate, resource, message, generationStatus, generationMessage, questionCount, subjectSlug, topicLabel}` where `generationStatus` is `EXTRACTED`, `DUPLICATES`, or `SKIPPED` for an already-imported URL. If no Q&A can be extracted it returns 422 `QA_EXTRACTION_FAILED` and the job is persisted as `FAILED` with a specific message. Other errors: 400 like `BLOCKED_ADDRESS`, `INVALID_URL_PORT`, `INVALID_URL_SCHEME`, `ROBOTS_DISALLOWED`; 502 `FETCH_FAILED`. Rate-limited 10/min/IP. |
| GET | `/api/admin/resources/jobs` | **ADMIN.** Recent ingestion jobs with status, error, HTTP status and extraction status/message. |
| GET | `/api/admin/resources/jobs/{id}` | **ADMIN.** Job, imported resource (metadata + extracted excerpt) and its extracted draft/published questions for review. |
| POST | `/api/admin/resources/jobs/{id}/retry` | **ADMIN.** Retry fetching/extraction for a failed job, or re-extract Q&A from saved content for a job that has a resource (already-published jobs are not changed). Returns `IngestResult`; near-similar drafts are saved with warnings and reported as flagged drafts rather than rejected, while exact-title duplicates remain skipped; 422 `QA_EXTRACTION_FAILED` with persisted failure details when no pairs can be extracted. |
| POST | `/api/admin/resources/jobs/{id}/publish` | **ADMIN.** Approve/publish the extracted resource and its draft questions into their matching subject/topic learning section. Returns `{message, job, resource, publishedQuestions}`. |
| DELETE | `/api/admin/resources/jobs/{id}` | **ADMIN.** Delete an ingestion job with its imported resource and extracted questions → 204. |
| PUT | `/api/admin/resources/{id}` | **ADMIN.** Edit imported resource fields before publishing (`title`, `summary`, `publisher`, `author`, `publicationDate`, `attribution`, `subjectId`, `topicLabel`, `extractedContent`, `sourceType`). |
| POST | `/api/admin/resources/{id}/publish` | **ADMIN.** Publish this resource and any draft questions linked to it/jobs. |
| DELETE | `/api/admin/resources/{id}` | **ADMIN.** Delete a resource with its linked jobs/questions → 204. |
| POST | `/api/admin/resources` | **ADMIN.** Manual curated resource: `{url, title, publisher?, author?, publicationDate?, subjectId?, topicLabel?, summary, attribution?, sourceType?}` → 201. No fetch is performed. |

## Admin question preflight and deterministic cleanup

All routes below are **ADMIN only** (`403` for normal users). None use AI or external services.

### Admin question review/edit with similarity preflight

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/admin/questions` | List active (non-archived) questions for review. Query `status?, resourceId?, jobId?, search?` → `AdminQuestionSummary[]` including `similarityWarning`, `sourceResourceId`, `ingestionJobId` and archive fields. |
| GET | `/api/admin/questions/{id}` | Full editable question detail including answers, follow-ups, references, tags, category IDs and `similarityWarning`. |
| POST | `/api/admin/questions/check-similarity` | Query `excludeId?`; body uses the same question fields as create/edit (`title`, `subjectId`, `topicId`, optional `subtopicId`, `difficulty`, `experienceLevel`, `questionType`, `tags`, answer fields, etc.). Runs deterministic normalization, similarity and taxonomy rules and returns `QuestionSimilarityCheck`: `{hasWarnings, exactMatch, message, matches[], suggestedCategory}`. `matches` contain `{id, slug, title, subjectId, subjectTitle, topicId, topicTitle, publicationStatus, exact, similar, score, titleSimilarity, contentSimilarity, tfidfCosine, sharedTokens, reasons[]}`. `suggestedCategory` has `{subjectId, subjectSlug, subjectTitle, topicId, topicSlug, topicTitle, status: CONFIDENT|NEEDS_REVIEW, confidence, score, reason, evidence[]}`. |
| POST | `/api/admin/questions` | Create a question after preflight. Body is the edit payload plus optional `acknowledgeSimilar`. If exact/similar matches exist and `acknowledgeSimilar=true` is absent, returns **409 `SIMILAR_QUESTIONS_FOUND`** with the warning message so the admin can review and explicitly choose to save it as distinct. Successful response is **201** `AdminQuestionDetail` with `similarityWarning` set when the saved question matched an existing one. |
| PUT | `/api/admin/questions/{id}` | Edit a question. Runs the same preflight excluding the question itself and applies the same `SIMILAR_QUESTIONS_FOUND` acknowledgement rule. |
| POST | `/api/admin/questions/{id}/publish` | Publish a draft question (`PUBLISHED`). |
| POST | `/api/admin/questions/{id}/unpublish` | Move a published question back to `DRAFT`. |
| DELETE | `/api/admin/questions/{id}` | Delete a question → 204. Cleanup itself never hard-deletes; it soft-archives duplicates. |

Similarity rules are deterministic: exact normalized title or normalized question+answer content keys mark an exact duplicate; near-duplicates require combined title and answer evidence (token Jaccard, TF-IDF cosine) rather than a shared keyword alone. Category suggestions with insufficient evidence return `NEEDS_REVIEW` instead of guessing.

### Question bank cleanup

Analysis and apply are **persistent, resumable background jobs** stored in PostgreSQL. `POST /api/admin/question-bank/cleanup/jobs` returns immediately with a job in `QUEUED`; a scheduled worker advances bounded analysis/apply batches and commits checkpoints after each batch. Browser refresh, Render restart/sleep and temporary database outages resume from the last committed batch; jobs never redo completed batches or duplicate apply operations. Only one active cleanup job is allowed (partial unique index + DB lease/claim), and unfinished apply jobs must be resumed before starting a new analysis.

Job statuses: `QUEUED`, `ANALYZING`, `ANALYSIS_COMPLETED`, `READY_TO_APPLY`, `APPLYING`, `COMPLETED`, `FAILED`, `INTERRUPTED`, `SUPERSEDED`.

| Method | Path | Description |
| --- | --- | --- |
| POST | `/api/admin/question-bank/cleanup/jobs` | Start (or return the active) persistent cleanup analysis job immediately → **202** `CleanupJobView`. Optional body `{refresh:true}` supersedes a `READY_TO_APPLY`/interrupted non-applying plan and starts a new analysis; requesting refresh while changes are applying → **409 `CLEANUP_APPLY_PENDING`**. |
| GET | `/api/admin/question-bank/cleanup/jobs` | Recent cleanup jobs (`limit` clamped 1–100) with status, phase, progress, counts, error and saved plan. |
| GET | `/api/admin/question-bank/cleanup/jobs/latest` | Latest job so a browser refresh restores live progress, saved preview, result and error state; returns **204** when no job exists. |
| GET | `/api/admin/question-bank/cleanup/jobs/{id}` | One job's persistent state: `{id, status, phase, progressPercent, totalQuestions, processedQuestions, duplicateGroupsCount, duplicatesToArchive, categoryCorrectionsCount, needsReviewCount, errorCount, lastError, preview, applyTotal, applyProcessed, archivedAppliedCount, categoryChangesAppliedCount, runId, run, resultMessage, ...}`. |
| POST | `/api/admin/question-bank/cleanup/jobs/{id}/resume` | Resume a `FAILED` or `INTERRUPTED` job from its last committed checkpoint (`QUEUED` for analysis, `APPLYING` for apply) → **202** `CleanupJobView`. Idempotent for already active/finished jobs; saved progress/checkpoints are preserved. |
| POST | `/api/admin/question-bank/cleanup/jobs/{id}/apply` | Confirm a `READY_TO_APPLY` job. Body `{fingerprint}` must equal the job's saved preview fingerprint. Missing/blank fingerprint → **400 `CLEANUP_FINGERPRINT_REQUIRED`**; stale/mismatched plan → **409 `CLEANUP_PLAN_CHANGED`**; analysis not ready → **409 `CLEANUP_ANALYSIS_NOT_READY`**. Persists idempotent `ARCHIVE`/`CATEGORY` operations and returns **202** `APPLYING`; worker applies them in saved DB batches. Re-confirming `APPLYING`/`COMPLETED` is idempotent. On failure the job records a sanitized error and `FAILED` run status; resume continues only pending operations. |
| GET | `/api/admin/question-bank/cleanup/preview` | Compatibility read of the latest persisted saved preview without running analysis. Returns the `CleanupPreview` shape (`{generatedAt, totalAnalyzed, duplicateGroupsCount, duplicatesToArchive, exactDuplicateGroups[], similarDuplicateGroups[], recommendedCategoryChanges[], needsReviewItems[], fingerprint, alreadyClean, ...}`); **409 `CLEANUP_ANALYSIS_REQUIRED`** when no saved preview exists. |
| POST | `/api/admin/question-bank/cleanup/apply` | Compatibility confirm alias for the latest job using `{fingerprint}`; same validation/apply behavior as `POST .../jobs/{id}/apply`. |
| GET | `/api/admin/question-bank/cleanup/runs` | Cleanup runs with status `APPLYING`/`APPLIED`/`FAILED`/`REVERSED`, counts, fingerprint, timestamps, archived-question details and category changes. Only `APPLIED` runs can be reversed. |
| POST | `/api/admin/question-bank/cleanup/runs/{id}/reverse` | Restore still-archived questions from the run and revert its category changes when the item is still in the state applied by the run; manually restored/changed items are skipped and counted. Idempotent: reversing again returns `alreadyReversed=true` with zero restored/reverted. Unfinished runs → **409 `CLEANUP_RUN_NOT_APPLIED`**. |
| GET | `/api/admin/question-bank/cleanup/archived` | Archived questions available for restore, with archive reason/run/actor/time. |
| POST | `/api/admin/question-bank/cleanup/archived/{id}/restore` | Restore one archived question to the active bank with preserved content; idempotent (`restored=false` if not archived). |
| GET | `/api/admin/question-bank/cleanup/audit` | Query `limit` (clamped 1–300) → cleanup/restore audit history (`QUESTION_CLEANUP_APPLIED`, `QUESTION_ARCHIVED`, `QUESTION_CLEANUP_CATEGORY_UPDATED`, `QUESTION_RESTORED`, `QUESTION_CLEANUP_REVERSED`, `QUESTION_CLEANUP_RESTORED`, `QUESTION_CLEANUP_CATEGORY_REVERTED`). |

Error states expose `lastError` with credentials, tokens and connection URLs redacted. Archived questions are excluded from all learner-facing queries (search, lists, detail, revision, mock, roadmap/dashboard/review flows), from admin review lists, and from duplicate detection.

### Answer consolidation

Deterministic, admin-only cleanup of duplicate answer sections (`QUICK` / Interview-ready, `DETAILED` / Detailed technical explanation, `REAL_WORLD` / Real-world answer) on existing database questions, including imported/edited records. Preview never changes data; apply requires the preview fingerprint and snapshots every original section for rollback.

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/admin/question-bank/answer-consolidation/preview` | Scan active questions and return `{generatedAt, totalQuestionsScanned, questionsChanged, duplicateBlocksRemoved, charsBefore, charsAfter, items[], fingerprint, alreadyConsolidated}`. Each item contains before/after `{quick, detailed, realWorld}` sections, `removedBlocks`, `reasons[]` and character counts. Read-only; safe to call repeatedly. |
| POST | `/api/admin/question-bank/answer-consolidation/apply` | Body `{fingerprint}`. Missing/blank → **400 `ANSWER_CONSOLIDATION_FINGERPRINT_REQUIRED`**; stale plan → **409 `ANSWER_CONSOLIDATION_STALE`**; nothing left → **409 `ANSWER_CONSOLIDATION_EMPTY`**. Preserves distinct details and code, snapshots originals in `answer_consolidation_items`, updates `question_answers`, marks `questions.answers_consolidated_at`/`answers_consolidated_run_id` so seeding will not overwrite consolidated answers, records audit history, and returns the run plus refreshed preview. |
| GET | `/api/admin/question-bank/answer-consolidation/runs` | Query `limit` (1–50, default 20) → applied/rolled-back runs with preserved original and consolidated sections. |
| GET | `/api/admin/question-bank/answer-consolidation/runs/{id}` | One consolidation run with item snapshots. |
| POST | `/api/admin/question-bank/answer-consolidation/runs/{id}/rollback` | Restore all original sections from the snapshots and clear the consolidation marker (idempotent; skips questions owned by a newer consolidation run and reports counts). |
| GET | `/api/admin/question-bank/answer-consolidation/audit` | Query `limit` (1–300, default 100) → audit entries for `ANSWER_CONSOLIDATION_APPLIED` and `ANSWER_CONSOLIDATION_ROLLED_BACK`. |

### Session behavior during backend outages

Only HTTP **401** invalidates the stored token and clears the session. Temporary Render wake/outage responses (**502/503/504**), network failures and cold starts keep the token/user and retry session restoration once the backend is available; they never trigger an automatic admin logout.

## Coding Playground (embedded in Coding Practice)

In the UI, Playground exercises are the **Java Playground** tab inside Coding Practice; the former `/playground` route redirects to `/coding?tab=playground` and the separate menu entry was removed. The `/api/playground` endpoints remain for compatibility and are served by the same shared runner proxy.

The Spring Boot app **never compiles or runs submitted code**. These authenticated endpoints proxy execution only to a separately deployed, hardened sandbox runner (shared with `POST /api/coding/problems/{slug}/run`). The runner is disabled by default (`PLAYGROUND_RUNNER_ENABLED=false`); when disabled, unconfigured or unreachable, `POST /api/playground/run` and the coding run endpoint return HTTP 200 with `status: "UNAVAILABLE"`, `executed: false`, no execution output and a clear `message` — never an unsafe in-process fallback.

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/playground/exercises` | Query optional `language` (currently `JAVA`; omit returns all languages) → `PlaygroundExerciseSummary[]` with `{id, slug, title, language, difficulty, topic, summary, sampleCount}`. |
| GET | `/api/playground/exercises/{slug}` | Exercise detail: `{id, slug, title, language, difficulty, topic, description, starterCode, solutionCode, hints[], samples[{id, input, expectedOutput, explanation}]}`. 404 if not found. |
| POST | `/api/playground/run` | Body `{language, code, stdin?, exerciseSlug?, sampleId?}`. `language` currently only `JAVA` (unsupported → 400 `UNSUPPORTED_LANGUAGE`); limits: 20,000 code chars (`400 CODE_TOO_LONG`), 20,000 stdin chars (`400 STDIN_TOO_LONG`); `sampleId` must belong to the exercise (`400 INVALID_SAMPLE`). Returns `{status, language, stdout, stderr, compilerOutput, exitCode, durationMs, timedOut, executed, expectedOutput, outputMatches, comparisonMessage, message}`. When a sample is supplied and execution happens, stdout is compared with the sample expected output forgiving line endings/trailing whitespace (`outputMatches true|false`, `comparisonMessage`). Timeouts/compile errors are reported explicitly; `UNAVAILABLE` has `executed=false` and `outputMatches` unset/null. |

Runner deployment, TLS/token requirements, container hardening and the network-isolation architecture are documented in [`sandbox/README.md`](../sandbox/README.md).

## AI

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/ai/status` | `{enabled, keyConfigured, available, provider, model, dailyLimitPerUser, requestsToday, remainingToday, message}` — never returns secrets. |
| POST | `/api/ai/chat` | Body `{message (max 4000), context? (max 8000)}` → `{answer, aiGenerated, provider, model, disclaimer}`. 409 `AI_NOT_CONFIGURED`, 429 `AI_LIMIT_REACHED`, 502 `AI_PROVIDER_ERROR` when unavailable. |
| GET | `/api/admin/ai/config` | **ADMIN.** Provider config incl. env var name and availability; never the key. |
| PUT | `/api/admin/ai/config` | **ADMIN.** Update `{baseUrl?, model?, enabled?, maxOutputTokens? 128-4096, temperature? 0-1.5, dailyRequestLimit? 1-500}`. Base URL must be https (http allowed only localhost/127.0.0.1). |

## Dashboard, analytics, search, health

| Method | Path | Description |
| --- | --- | --- |
| GET | `/api/dashboard` | Readiness score + breakdown, counts, weakest/strongest/recommended topics, upcoming revisions, recent activity, streak, daily goal. |
| GET | `/api/analytics` | Query `days=30` (clamped) → activity series, per-subject mastery, difficulty mix, coding, mock trend, revision health, streaks. |
| GET | `/api/search` | Query `q` (required), `type=ALL|QUESTION|CODING|SYSTEM_DESIGN|SCENARIO|RESOURCE|TOPIC|BOOKMARK`, `page`, `size` → paged search results with routes. |
| GET | `/api/health` | Liveness check (no auth). |
| GET | `/actuator/health` | Spring health incl. DB (no auth). |
