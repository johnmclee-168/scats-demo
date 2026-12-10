/*
 * Small fetch wrapper for the APIs: adds the bearer token, parses JSON and turns RFC 9457 problem
 * details into ApiError with a readable message.
 */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

export type TokenProvider = () => string | undefined;

export async function apiGet<T>(baseUrl: string, path: string, token: TokenProvider, fetchFn: typeof fetch = fetch): Promise<T> {
  const headers: Record<string, string> = { accept: 'application/json' };
  const t = token();
  if (t) headers.authorization = `Bearer ${t}`;
  const res = await fetchFn(`${baseUrl}${path}`, { headers });
  if (!res.ok) {
    let detail = res.statusText;
    try {
      const body = (await res.json()) as { detail?: string; title?: string };
      detail = body.detail ?? body.title ?? detail;
    } catch {
      /* not JSON */
    }
    throw new ApiError(res.status, `${res.status}: ${detail}`);
  }
  return (await res.json()) as T;
}
