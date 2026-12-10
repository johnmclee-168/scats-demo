/*
 * Polling helper used instead of fixed sleeps: retries `fn` until it resolves without throwing
 * (and, if given, until `until(value)` is true) or the timeout expires. The last error is reported.
 */
export interface EventuallyOptions<T> {
  timeoutMs?: number;
  intervalMs?: number;
  until?: (value: T) => boolean;
  description?: string;
}

export async function eventually<T>(
  fn: () => Promise<T> | T,
  { timeoutMs = 60_000, intervalMs = 1_000, until, description = 'condition' }: EventuallyOptions<T> = {},
): Promise<T> {
  const deadline = Date.now() + timeoutMs;
  let lastError: unknown;
  for (;;) {
    try {
      const value = await fn();
      if (!until || until(value)) return value;
      lastError = new Error(`${description} not met; last value: ${JSON.stringify(value)}`);
    } catch (e) {
      lastError = e;
    }
    if (Date.now() + intervalMs > deadline) {
      const reason = lastError instanceof Error ? lastError.message : String(lastError);
      throw new Error(`Timed out after ${timeoutMs} ms waiting for ${description}: ${reason}`);
    }
    await new Promise((r) => setTimeout(r, intervalMs));
  }
}
