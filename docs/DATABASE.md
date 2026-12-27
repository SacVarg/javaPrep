# Database

PostgreSQL 17 is the only required datastore. Schema is managed exclusively by Flyway (`backend/src/main/resources/db/migration/V1__init_schema.sql`). Hibernate runs with `ddl-auto: validate`; it never mutates the schema.

Connection pool is HikariCP (`DB_POOL_MAX`, default 8 local / 5 prod). JDBC URL may be provided directly (`jdbc:postgresql://...`) or as a provider-native `postgres://` / `postgresql://` URL — `DatabaseUrlEnvironmentPostProcessor` normalizes it to `jdbc:postgresql://` at startup.

## Conventions

- Surrogate `BIGSERIAL` primary keys; human-facing `slug` unique where content is addressable.
- Foreign keys are plain ID columns (no JPA `@ManyToOne`) to keep entities explicit and queries predictable.
- List-like fields are stored as JSON text (`*_json`) and parsed with bounded helpers; tags are comma-separated text.
- Timestamps are `TIMESTAMPTZ` in UTC; dates use `DATE`.
- Check constraints and unique constraints enforce enum-like values and ownership uniqueness (e.g. one progress row per `(user_id, entity_type, entity_id)`).

## Tables

### Identity and accounts
| Table | Purpose | Notable constraints |
| --- | --- | --- |
| `users` | Account, role (`USER`/`ADMIN`), profile/goals | unique `email`; daily goal, target role/date |
| `audit_logs` | Security/business audit trail | indexed by user and time |

### Curriculum
| Table | Purpose |
| --- | --- |
| `subjects` | 20 subjects with category, icon, color, ordering |
| `topics` | Topics within subjects (indexed by subject) |
| `subtopics` | Optional subtopic layer under topics |
| `questions` | Question text, difficulty, experience level, type, Java/Spring versions, tags, `publication_status` (`DRAFT`/`PUBLISHED`), `frequently_asked`, source resource/ingestion job links, `similarity_warning` (near-duplicate warning on created/imported drafts), soft-archive columns `archived_at`, `archived_by`, `archived_by_run_id`, `archive_reason`, and answer-consolidation markers `answers_consolidated_at`, `answers_consolidated_run_id`; indexed by subject/topic/difficulty/type and `archived_at`. Archived rows are excluded from learner queries, admin review lists and duplicate detection. |
| `question_answers` | Three answer formats per question (`QUICK`, `DETAILED`, `REAL_WORLD`) |
| `follow_up_questions` | Follow-up prompt + answer per question |
| `question_relations` | Related question links with relation type |

### Practice content
| Table | Purpose |
| --- | --- |
| `coding_problems` | Problem statement, constraints, examples, starter code, hints, complexities, edge cases, optional Java/optimized solutions |
| `coding_test_cases` | Input, expected output, explanation per problem |
| `coding_attempts` | User-submitted code, self-reported pass flag, notes, time spent (never executed server-side) |
| `sql_exercises` | Description, schema, sample data, expected result, hint, solution, explanation |
| `system_design_problems` | HLD/LLD fields: requirements, NFRs, capacity, architecture, API, DB design, scaling, failure, security, bottlenecks, trade-offs, Java sketch |
| `production_scenarios` | Incident story fields: symptoms, questions, investigation, tools, root causes, steps, resolution, prevention, interview answer |
| `learning_resources` | Curated/ingested resources: URL, title, publisher, author, summary, attribution, `publication_status` (`DRAFT`/`PUBLISHED`), extracted excerpt for admin review, source ingestion job link |
| `resource_ingestion_jobs` | Ingestion history with status, HTTP code, error, resulting resource, subject/topic classification, extraction status (`NOT_STARTED`/`EXTRACTED`/`DUPLICATES`/`FAILED`/`SKIPPED`), extraction message/count and approval timestamp |

### Admin cleanup, answer consolidation and Coding Playground
| Table | Purpose | Notable constraints/columns |
| --- | --- | --- |
| `question_cleanup_runs` | Deterministic question-bank cleanup run history | `created_by`, `job_id`, `created_at`, `updated_at`, `fingerprint`, `status` (`APPLYING`/`APPLIED`/`FAILED`/`REVERSED`), counts (`archived_count`, `category_change_count`, `exact_duplicate_count`, `similar_duplicate_count`, `needs_review_count`), `plan_json`, `changes_json` (archived items + category before/after state for restore/reversal), `reversed_at`, `reversed_by`; indexes on `created_at DESC` and `job_id` |
| `question_cleanup_jobs` | Persistent resumable cleanup analysis/apply jobs | status (`QUEUED`/`ANALYZING`/`ANALYSIS_COMPLETED`/`READY_TO_APPLY`/`APPLYING`/`COMPLETED`/`FAILED`/`INTERRUPTED`/`SUPERSEDED`), phase, batch/pair batch sizes, snapshot cursor, compare `(i,j)`, totals/progress/error counts, saved `plan_json`/fingerprint, apply phase/totals, `run_id`, result message, lease owner/expiry, `auto_resume`; partial unique index enforces at most one active job; indexes for listing and claim/recovery |
| `question_cleanup_job_items` | Per-job question snapshots with deterministic text and completeness metadata | unique `(job_id, question_id)` and `(job_id, position)`; cascade on job delete |
| `question_cleanup_job_pairs` | Persisted exact/similar duplicate pair results with reasons | unique `(job_id, pair_order)`; cascade on job delete |
| `question_cleanup_job_operations` | Idempotent apply operations checkpointed per job (`ARCHIVE`/`CATEGORY`) | unique `(job_id, op_index)`, status (`PENDING`/`DONE`/`SKIPPED`), payload JSON, processed time; pending index for batch selection |
| `answer_consolidation_runs` | Applied answer-section consolidation run history | `created_by`, `created_at`, `updated_at`, `fingerprint`, `status` (`APPLIED`/`ROLLED_BACK`), question/section/character counts, `rolled_back_at`, `rolled_back_by`; index on `created_at DESC, id DESC` |
| `answer_consolidation_items` | Preserved original and consolidated answer sections per question for rollback | unique `(run_id, question_id)`; original/consolidated `quick`/`detailed`/`real_world` text (NOT NULL snapshots), `removed_blocks`, `reasons`, `rolled_back_at`; cascade on run delete |
| `playground_exercises` | Seeded Coding Playground exercises (Java first, language-extensible) | unique `slug`; `language` (check constraint dropped in V5 to allow future languages), `difficulty` check, `topic`, `description`, `starter_code`, `solution_code`, `hints_json`, `sort_order`; index on `language` |
| `playground_samples` | Sample stdin/expected stdout for a playground exercise | FK `exercise_id` → `playground_exercises` `ON DELETE CASCADE`; `input`, `expected_output`, `explanation`, `sort_order` |

Cleanup never hard-deletes questions: duplicate copies receive `archived_at`, `archived_by`, `archived_by_run_id` and `archive_reason` while their `question_answers`, code examples, references and metadata stay intact. Restore/reverse clear the archive fields; category changes are stored with original and recommended subject/topic IDs so a run can be reversed. Every cleanup/restore/reverse action is also appended to `audit_logs`. Analysis/apply progress is checkpointed in the job/item/pair/operation tables; interrupted jobs resume from committed checkpoints without repeating completed batches or duplicating applied operations. Answer consolidation stores full before/after snapshots in `answer_consolidation_items`; applying sets `questions.answers_consolidated_at` so `ContentSeeder` preserves consolidated answers across restarts, and rollback restores every original section and clears the marker.

### Learning state
| Table | Purpose | Notable constraints |
| --- | --- | --- |
| `user_progress` | One row per `(user, entity_type, entity_id)` with status, confidence, attempts, SM-2 fields (`ease_factor`, `interval_days`, `repetitions`, `next_review_at`) | unique `(user_id, entity_type, entity_id)`; indexed for due queries |
| `user_question_attempts` | Question attempt history (rating, confidence, answer text, time, source) | indexed by user/time and question |
| `revision_schedule` | Revision queue entries by scheduled date/status | indexed `(user_id, scheduled_date, status)` |
| `learning_paths` | Generated roadmap metadata (goal, dates, daily minutes, status) | indexed by user |
| `learning_tasks` | Daily tasks linked optionally to subject/topic/question/coding/design/scenario | indexed `(path_id, scheduled_date)` |
| `bookmarks` | User bookmarks per entity | unique per user/entity |
| `personal_notes` | Private notes per entity | unique per user/entity |

### Mock interviews
| Table | Purpose |
| --- | --- |
| `mock_interviews` | Session mode, evaluator (`RULE_BASED`/`AI`), status, progress index, total score |
| `mock_interview_questions` | Selected question sequence per session, asked/answered timestamps |
| `mock_interview_answers` | Answer text, five score dimensions, overall score, feedback, missing concepts JSON, model answer, evaluator |

### AI
| Table | Purpose |
| --- | --- |
| `ai_provider_configuration` | Single active provider row: name, base URL, model, key env var name, limits; **no API key** |
| `ai_usage` | Per-request usage/quota record (user, provider, endpoint, success, error) |

## Migrations

- `V1__init_schema.sql` creates all tables, indexes, check constraints and the default AI provider configuration row.
- `V2__admin_users_and_ingestion_workflow.sql` adds username/active admin-managed accounts, question/resource publication status, frequently-asked flag, source/job links, extracted content and ingestion classification/extraction fields.
- `V3__extracted_question_statuses.sql` expands the extraction status constraint with `EXTRACTED` and `DUPLICATES`.
- `V4__question_cleanup_and_playground.sql` adds question archive/similarity-warning columns and `idx_questions_archived`, `question_cleanup_runs`, `playground_exercises` and `playground_samples`.
- `V5__playground_language_extensible.sql` drops `chk_playground_language` so additional runner languages can be added without altering the exercise table.
- `V6__resumable_cleanup_jobs.sql` extends `question_cleanup_runs` (`job_id`, `updated_at`, expanded status constraint with `APPLYING`/`FAILED`) and adds `question_cleanup_jobs`, `question_cleanup_job_items`, `question_cleanup_job_pairs` and `question_cleanup_job_operations` with checkpoint/claim/idempotency constraints and indexes.
- `V7__answer_consolidation.sql` adds `answer_consolidation_runs`, `answer_consolidation_items` and `questions.answers_consolidated_at` / `answers_consolidated_run_id` with indexes and FK.
- Add new migrations as `V8__description.sql` etc.; never edit an applied migration.
- Seed content is **not** in migrations. It is loaded idempotently by `ContentSeeder` from YAML at startup (`APP_SEED_ENABLED`).

## Seeded data (actual)

| Entity | Count |
| --- | --- |
| Subjects | 20 (topics/subtopics nested) |
| Questions | 186 (each with 3 answer formats, follow-ups, references) |
| Coding problems | 19 |
| SQL exercises | 10 |
| System design problems | 8 (4 HLD + 4 LLD) |
| Production scenarios | 12 |
| Learning resources | 44 |
| Playground exercises | 4 Java exercises with samples, hints and sample solutions |

Seeding upserts by slug/URL and replaces answers/follow-ups/test cases, so restarts are idempotent. Existing seeded questions keep category corrections applied by admins/cleanup across restarts (the seeder does not overwrite an existing question's subject/topic/subtopic fields). Questions marked by an applied answer consolidation keep their consolidated answers across restarts; rolling back clears the marker and restores the original sections. The 186-question seed is quality-first and designed for expansion following `docs/CONTENT_GUIDELINES.md`.

## Backup/operations notes

- On managed Postgres (Neon/Render) rely on provider backups/PITR.
- Seed rollback: drop/recreate schema and set `APP_SEED_ENABLED=false` to run empty; not recommended for production content changes without a migration plan.
- `GET /api/health` (liveness) and `/actuator/health` (includes DB check) are available for probes.
