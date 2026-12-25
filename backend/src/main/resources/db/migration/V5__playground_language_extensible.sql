-- Keep the schema extensible for additional languages in the sandbox runner.
ALTER TABLE playground_exercises DROP CONSTRAINT IF EXISTS chk_playground_language;
