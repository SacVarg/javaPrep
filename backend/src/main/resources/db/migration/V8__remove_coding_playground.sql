-- Remove the retired coding playground tables. Coding Practice problems, test cases,
-- attempts and learner progress/bookmarks/notes live in separate tables and are unaffected.
DROP TABLE IF EXISTS playground_samples;
DROP TABLE IF EXISTS playground_exercises;
