# Content Guidelines

Seed content lives in `backend/src/main/resources/seed/` and is loaded idempotently by `ContentSeeder`. Content is authored as YAML and validated during seeding; malformed entries fail startup or are rejected by the seeder so broken content never reaches the database silently.

## Files

| File | Contents |
| --- | --- |
| `subjects.yml` | 18 subjects with category, description, icon, color and nested topics/subtopics |
| `questions/*.yml` | One file per subject; 92 questions total (5–6 per subject) |
| `coding-problems.yml` | 19 Java coding problems |
| `sql-exercises.yml` | 10 SQL exercises |
| `system-design.yml` | 8 system design problems (4 HLD + 4 LLD) |
| `scenarios.yml` | 12 production troubleshooting scenarios |
| `resources.yml` | 44 curated learning resources |

## Question quality bar

Every seeded question must contain:

1. **Title** phrased as an interview question (not a topic label).
2. **Metadata:** `subject`, optional topic/subtopic, `difficulty` (`EASY|MEDIUM|HARD|EXPERT`), `experienceLevel` (`JUNIOR|MID|SENIOR|LEAD|ARCHITECT`), `questionType` (`CONCEPTUAL|SCENARIO|CODING|ARCHITECTURE|TROUBLESHOOTING`), tags, optional `javaVersion`/`springVersion`.
3. **Three answer formats:**
   - `quick` — a 30–60 second interview opener with the direct answer and core mechanism.
   - `detailed` — depth: internals, guarantees, edge cases, comparisons.
   - `realWorld` — production trade-offs, failure modes, observability, and a concrete example/evidence.
4. **Follow-ups** — at least a few realistic interviewer probes with answers.
5. **Interview scaffolding** — practical example, common mistakes, interviewer expectations, code example where relevant.
6. **References** — credible official documentation/books/specs where applicable.
7. **No duplications** across subjects; cross-subject overlap is fine only when the angle differs.

### Authoring rules

- YAML plain scalars cannot contain `: ` unquoted — quote any title/prompt containing a colon followed by a space.
- Blank strings are treated as missing by the seeder; test cases cannot rely on empty-string fields.
- Enums must match Java enum names exactly (see list above).
- Stability: `slug` is the upsert key. Renaming a slug creates a new row and orphans user progress; prefer editing text under an existing slug. If a slug must change, plan a data migration.
- Upsert behavior: answers, follow-ups, test cases and relations are replaced on re-seed; user progress/bookmarks/notes are keyed by IDs and preserved.
- Keep question IDs stable in practice; link related questions by slug in seed and let the seeder resolve to IDs.

## Coding problems

Each problem includes: `slug`, `title`, `topic`, `difficulty`, `description`, constraints, input/output format, example input/output, Java `starterCode`, 2+ progressive hints, expected approach, time/space complexity, edge cases, explanation, sample test cases, tags, and a compiling Java solution (`javaSolution`/`optimizedSolution`). Solutions are reviewed for correctness against the stated constraints; we do not claim automated execution verification of seed solutions.

## SQL exercises

Each includes a realistic schema, sample data, task description, expected result, hint, solution SQL and explanation. Target PostgreSQL syntax. Exercises should be solvable from the provided schema alone.

## System design

HLD problems cover requirements, NFRs, capacity estimation, architecture sketch, API design, data model, components, data flow, scaling, failure handling, security, bottlenecks, trade-offs and a Java implementation sketch. LLD problems focus on class/responsibility design, concurrency and extensibility. Each must list reusable patterns as tags.

## Production scenarios

Each scenario is a plausible incident with symptoms, clarifying questions, investigation approach, tools, root causes (including competing hypotheses), troubleshooting steps, resolution, prevention and a concise first-person interview narration. Avoid fabricated specific company claims; examples are illustrative.

## Resources

Only curated metadata and short summaries are stored, with attribution and source type (`OFFICIAL|EDUCATIONAL|COMMUNITY|INGESTED`). Never copy full copyrighted pages. Ingested pages store title, metadata and a short derived summary only; respect robots.txt and licensing.

## Current volume honesty

The seeded curriculum is **quality-first and modest**: 92 questions across 18 subjects. It demonstrates every feature and provides genuine study value, but it is not a complete commercial question bank. Expanding toward 250–300+ questions should follow the same schema and quality bar; no filler or duplicate questions should be added just to inflate counts.
