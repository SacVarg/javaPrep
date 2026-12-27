/**
 * Browser-only SQL execution for SQL Practice.
 *
 * Every run spins up a brand-new in-memory PGlite (PostgreSQL-compatible) database,
 * loads the exercise schema + sample rows, executes the learner's SQL and closes the
 * database. No production database, server credential or shared state is ever used.
 */

export interface SqlTable {
  columns: string[];
  rows: string[][];
  command?: string;
  affectedRows?: number;
}

export interface SqlRunOutcome {
  status: 'PASSED' | 'FAILED' | 'ERROR';
  error?: string;
  actual?: SqlTable;
  expected?: SqlTable;
  message: string;
  durationMs: number;
}

export interface SqlExerciseInput {
  schemaSql: string;
  sampleDataSql?: string | null;
  expectedResult?: string | null;
  sql: string;
}

function cellText(value: unknown): string {
  if (value === null || value === undefined) return 'NULL';
  if (value instanceof Date) return value.toISOString();
  if (typeof value === 'object') {
    try {
      return JSON.stringify(value);
    } catch {
      return String(value);
    }
  }
  return String(value);
}

function cleanLines(text: string): string[] {
  return text.replace(/\r\n/g, '\n').replace(/\r/g, '\n').split('\n');
}

/**
 * Parses the psql-style fixed-width expected output stored in the seed file:
 *
 *   department  employee  salary
 *   ----------  --------  ------
 *   Engineering Alice     120000
 *
 * Column boundaries come from the dashed separator line, so values containing
 * spaces (for example "Clean Code") stay in one cell.
 */
export function parseExpectedTable(expectedResult?: string | null): SqlTable | undefined {
  if (!expectedResult || !expectedResult.trim()) return undefined;
  const lines = cleanLines(expectedResult).map((line) => line.replace(/\s+$/, ''));
  while (lines.length && !lines[0].trim()) lines.shift();
  while (lines.length && !lines[lines.length - 1].trim()) lines.pop();
  if (!lines.length) return undefined;

  const headerLine = lines[0];
  const second = lines[1] ?? '';
  const isSeparator = /^\s*-[\s-]*$/.test(second) && second.includes('-');
  const columns = splitColumns(headerLine, isSeparator ? second : undefined, true);
  const dataLines = isSeparator ? lines.slice(2) : lines.slice(1);

  const rows = dataLines
    .filter((line) => line.trim().length > 0)
    .map((line) => {
      if (isSeparator) {
        const cells = sliceBySeparator(line, second, columns.length);
        if (cells) return cells.map((cell) => cell.trim());
      }
      return line.trim().split(/\s+/).slice(0, Math.max(columns.length, 1));
    });

  return {
    columns: columns.map((c) => c.trim()),
    rows,
  };
}

function separatorStarts(separator: string): number[] {
  const starts: number[] = [];
  const re = /-+/g;
  let match: RegExpExecArray | null;
  while ((match = re.exec(separator)) !== null) starts.push(match.index);
  return starts;
}

function sliceBySeparator(line: string, separator: string, columnCount: number): string[] | null {
  const starts = separatorStarts(separator);
  if (starts.length !== columnCount || starts[0] !== headerIndent(separator)) return null;
  const cells: string[] = [];
  for (let i = 0; i < starts.length; i += 1) {
    const start = starts[i];
    const end = i + 1 < starts.length ? starts[i + 1] : line.length;
    cells.push(line.slice(start, end));
  }
  return cells;
}

function headerIndent(separator: string): number {
  return separator.search(/\S/);
}

function splitColumns(headerLine: string, separator: string | undefined, header: boolean): string[] {
  if (!separator) return headerLine.trim().split(/\s+/);
  const starts = separatorStarts(separator);
  if (!starts.length) return headerLine.trim().split(/\s+/);
  const cells: string[] = [];
  for (let i = 0; i < starts.length; i += 1) {
    const start = starts[i];
    const end = i + 1 < starts.length ? starts[i + 1] : headerLine.length;
    const value = headerLine.slice(start, end).trim();
    if (value) cells.push(value);
  }
  return cells.length ? cells : headerLine.trim().split(/\s+/);
}

function normalizeHeader(value: string): string {
  return value.trim().toLowerCase();
}

function valuesEqual(expected: string, actual: string): boolean {
  const e = expected.trim();
  const a = actual.trim();
  if (e === a) return true;
  const eNull = e === '' || e.toLowerCase() === 'null';
  const aNull = a === '' || a.toLowerCase() === 'null';
  if (eNull && aNull) return true;
  if (eNull !== aNull) return false;
  const eNumber = Number(e);
  const aNumber = Number(a);
  if (Number.isFinite(eNumber) && Number.isFinite(aNumber)) return eNumber === aNumber;
  // Treat dates with equivalent formatting (e.g. timestamps) as equal only when text matches.
  return false;
}

export function compareSqlResults(expected: SqlTable | undefined, actual: SqlTable | undefined): {
  matches: boolean | null;
  message: string;
} {
  if (!expected) return { matches: null, message: 'No expected output is stored for this exercise.' };
  if (!actual) return { matches: false, message: 'The query did not return a result set to compare with the expected output.' };

  const expectedColumns = expected.columns.map(normalizeHeader);
  const actualColumns = actual.columns.map(normalizeHeader);
  const columnsMatch = expectedColumns.length === actualColumns.length
    && expectedColumns.every((column, index) => column === actualColumns[index]);
  if (!columnsMatch) {
    return {
      matches: false,
      message: `Column mismatch: expected ${expected.columns.join(', ') || '(none)'}, got ${actual.columns.join(', ') || '(none)'}.`,
    };
  }
  if (expected.rows.length !== actual.rows.length) {
    return {
      matches: false,
      message: `Row count mismatch: expected ${expected.rows.length} row${expected.rows.length === 1 ? '' : 's'}, got ${actual.rows.length}.`,
    };
  }
  for (let rowIndex = 0; rowIndex < expected.rows.length; rowIndex += 1) {
    const expectedRow = expected.rows[rowIndex];
    const actualRow = actual.rows[rowIndex];
    for (let columnIndex = 0; columnIndex < expected.columns.length; columnIndex += 1) {
      const expectedValue = expectedRow[columnIndex] ?? '';
      const actualValue = actualRow[columnIndex] ?? '';
      if (!valuesEqual(expectedValue, actualValue)) {
        return {
          matches: false,
          message: `Row ${rowIndex + 1}, column "${expected.columns[columnIndex]}": expected ${expectedValue || 'NULL'}, got ${actualValue || 'NULL'}.`,
        };
      }
    }
  }
  return { matches: true, message: 'Your result matches the expected output.' };
}

function errorMessage(error: unknown): string {
  if (error instanceof Error) return error.message;
  if (typeof error === 'string') return error;
  if (error && typeof error === 'object' && 'message' in error) {
    return String((error as { message: unknown }).message);
  }
  return 'The SQL query failed.';
}

export async function runSqlExercise(input: SqlExerciseInput): Promise<SqlRunOutcome> {
  const started = typeof performance !== 'undefined' ? performance.now() : Date.now();
  const elapsed = () => Math.max(0, Math.round((typeof performance !== 'undefined' ? performance.now() : Date.now()) - started));
  const query = (input.sql ?? '').trim();
  const expected = parseExpectedTable(input.expectedResult);
  if (!query) {
    return {
      status: 'ERROR',
      error: 'Write a SQL query first.',
      expected,
      message: 'Write a SQL query first.',
      durationMs: 0,
    };
  }

  const { PGlite } = await import('@electric-sql/pglite');
  const db = new PGlite();
  try {
    if (input.schemaSql?.trim()) await db.exec(input.schemaSql);
    if (input.sampleDataSql?.trim()) await db.exec(input.sampleDataSql);

    const results = await db.exec(query, { rowMode: 'array' });
    const last = results.length ? results[results.length - 1] : undefined;
    const actual: SqlTable | undefined = last
      ? {
          columns: (last.fields ?? []).map((field) => field.name),
          rows: (last.rows ?? []).map((row) => {
            const values = Array.isArray(row) ? row : Object.values(row as Record<string, unknown>);
            return values.map(cellText);
          }),
          command: last.command,
          affectedRows: last.affectedRows,
        }
      : undefined;

    const comparison = compareSqlResults(expected, actual);
    if (comparison.matches === true) {
      return {
        status: 'PASSED',
        actual,
        expected,
        message: comparison.message,
        durationMs: elapsed(),
      };
    }
    if (comparison.matches === false) {
      return {
        status: 'FAILED',
        actual,
        expected,
        message: comparison.message,
        durationMs: elapsed(),
      };
    }
    return {
      status: 'FAILED',
      actual,
      expected,
      message: actual
        ? `Query executed (${actual.rows.length} row${actual.rows.length === 1 ? '' : 's'} returned).`
        : 'Query executed.',
      durationMs: elapsed(),
    };
  } catch (error) {
    return {
      status: 'ERROR',
      error: errorMessage(error),
      expected,
      message: errorMessage(error),
      durationMs: elapsed(),
    };
  } finally {
    try {
      await db.close();
    } catch {
      // In-memory database is discarded when the page closes.
    }
  }
}
