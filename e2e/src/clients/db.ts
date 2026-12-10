/*
 * Read-only database access for assertions (never for setup). Every query runs inside a
 * READ ONLY transaction so a test cannot change state by accident.
 */
import pg from 'pg';
import { config } from '../config.js';

let pool: pg.Pool | undefined;

export async function readOnlyQuery<T extends pg.QueryResultRow>(sql: string, params: unknown[] = []): Promise<T[]> {
  pool ??= new pg.Pool({ connectionString: config.dbUrl(), max: 2 });
  const client = await pool.connect();
  try {
    await client.query('BEGIN READ ONLY');
    const result = await client.query<T>(sql, params);
    await client.query('COMMIT');
    return result.rows;
  } catch (e) {
    await client.query('ROLLBACK');
    throw e;
  } finally {
    client.release();
  }
}

export async function closeDb(): Promise<void> {
  await pool?.end();
  pool = undefined;
}
