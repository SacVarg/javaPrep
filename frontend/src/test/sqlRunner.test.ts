import { describe, expect, it } from 'vitest';
import { compareSqlResults, parseExpectedTable, runSqlExercise } from '../utils/sqlRunner';

describe('SQL expected-output parsing and comparison', () => {
  it('parses psql-style fixed-width tables and preserves values containing spaces', () => {
    const parsed = parseExpectedTable(`
      category     product    revenue
      -----------  ---------  ---------
      Books        Java Book  80.00
      Books        Clean Code 50.00
      Electronics  Laptop     1000.00
    `);

    expect(parsed?.columns).toEqual(['category', 'product', 'revenue']);
    expect(parsed?.rows).toEqual([
      ['Books', 'Java Book', '80.00'],
      ['Books', 'Clean Code', '50.00'],
      ['Electronics', 'Laptop', '1000.00'],
    ]);
  });

  it('parses single-column and whitespace-separated expected output and ignores blank lines', () => {
    expect(parseExpectedTable('second_highest_salary\n---------------------\n80000\n')?.rows).toEqual([['80000']]);
    expect(parseExpectedTable('\n a  b\n 1  2\n\n')?.rows).toEqual([['1', '2']]);
    expect(parseExpectedTable('')).toBeUndefined();
    expect(parseExpectedTable(null)).toBeUndefined();
  });

  it('compares column names, row order and numeric formatting', () => {
    const expected = { columns: ['month', 'total'], rows: [['2025-01', '150.00']] };
    expect(compareSqlResults(expected, { columns: ['month', 'total'], rows: [['2025-01', '150']] }).matches).toBe(true);
    expect(compareSqlResults(expected, { columns: ['month', 'total'], rows: [['2025-02', '150.00']] }).matches).toBe(false);
    expect(compareSqlResults(expected, { columns: ['month', 'revenue'], rows: [['2025-01', '150.00']] }).message)
      .toContain('Column mismatch');
    expect(compareSqlResults(expected, { columns: ['month', 'total'], rows: [['2025-01', '150.00'], ['2025-02', '1.00']] }).message)
      .toContain('Row count mismatch');
    expect(compareSqlResults(expected, undefined).matches).toBe(false);
    expect(compareSqlResults(undefined, expected).matches).toBeNull();
  });
});

describe('SQL runner against isolated in-memory PGlite', () => {
  it('executes a PostgreSQL query against sample data and passes matching output', async () => {
    const outcome = await runSqlExercise({
      schemaSql: 'CREATE TABLE employees (id SERIAL PRIMARY KEY, name TEXT, salary INTEGER);',
      sampleDataSql: "INSERT INTO employees (name, salary) VALUES ('Alice', 100000), ('Bob', 80000);",
      expectedResult: 'second_highest_salary\n---------------------\n80000\n',
      sql: 'SELECT (SELECT DISTINCT salary FROM employees ORDER BY salary DESC OFFSET 1 LIMIT 1) AS second_highest_salary;',
    });

    expect(outcome.status).toBe('PASSED');
    expect(outcome.message).toContain('matches the expected output');
    expect(outcome.actual?.columns).toEqual(['second_highest_salary']);
    expect(outcome.actual?.rows).toEqual([['80000']]);
    expect(outcome.expected?.rows).toEqual([['80000']]);
    expect(outcome.durationMs).toBeGreaterThanOrEqual(0);
  }, 30_000);

  it('supports modern PostgreSQL features and reports mismatched actual output', async () => {
    const outcome = await runSqlExercise({
      schemaSql: 'CREATE TABLE events (id SERIAL PRIMARY KEY, category TEXT, amount NUMERIC(10,2), created_at DATE);',
      sampleDataSql: "INSERT INTO events (category, amount, created_at) VALUES ('Books', 50, '2025-01-01'), ('Books', 30, '2025-01-02'), ('Music', 20, '2025-02-01');",
      expectedResult: 'category  total  \n--------  -----\nBooks     80.00\nMusic     20.00\n',
      sql: `SELECT category, SUM(amount)::numeric(10,2) AS total, string_agg(id::text, ',' ORDER BY id) AS ids,
                   date_trunc('month', created_at) AS month
            FROM events GROUP BY category, date_trunc('month', created_at)
            ORDER BY category;`,
    });

    expect(outcome.status).toBe('FAILED');
    expect(outcome.actual?.columns).toEqual(['category', 'total', 'ids', 'month']);
    expect(outcome.actual?.rows[0][0]).toBe('Books');
    expect(outcome.actual?.rows[0][1]).toBe('80.00');
    expect(outcome.message).toContain('Column mismatch');
  }, 30_000);

  it('reports SQL syntax errors and empty queries as ERRORS without throwing', async () => {
    const syntax = await runSqlExercise({
      schemaSql: 'CREATE TABLE t (id INTEGER);',
      sampleDataSql: 'INSERT INTO t VALUES (1);',
      expectedResult: 'id\n--\n1\n',
      sql: 'SELECT * FORM t;',
    });
    expect(syntax.status).toBe('ERROR');
    expect(syntax.error).toMatch(/syntax error/i);
    expect(syntax.message).toBe(syntax.error);

    const empty = await runSqlExercise({
      schemaSql: 'CREATE TABLE t (id INTEGER);',
      expectedResult: 'id\n--\n1\n',
      sql: '   ',
    });
    expect(empty.status).toBe('ERROR');
    expect(empty.error).toBe('Write a SQL query first.');
  }, 30_000);

  it('returns FAILED when a valid query runs but the exercise has no stored expected output', async () => {
    const outcome = await runSqlExercise({
      schemaSql: 'CREATE TABLE t (id INTEGER, label TEXT);',
      sampleDataSql: "INSERT INTO t VALUES (1, 'Clean Code');",
      expectedResult: null,
      sql: 'SELECT id, label FROM t;',
    });
    expect(outcome.status).toBe('FAILED');
    expect(outcome.message).toBe('Query executed (1 row returned).');
    expect(outcome.actual?.rows).toEqual([['1', 'Clean Code']]);
  }, 30_000);
});
