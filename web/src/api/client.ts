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
  if (!res.ok) throw await toApiError(res);
  return (await res.json()) as T;
}

/** POST/PUT with a JSON body and extra headers (e.g. Idempotency-Key); returns the JSON response. */
export async function apiSend<T>(
  method: 'POST' | 'PUT',
  baseUrl: string,
  path: string,
  token: TokenProvider,
  body: unknown,
  extraHeaders: Record<string, string> = {},
  fetchFn: typeof fetch = fetch,
): Promise<T> {
  const headers: Record<string, string> = { accept: 'application/json', 'content-type': 'application/json', ...extraHeaders };
  const t = token();
  if (t) headers.authorization = `Bearer ${t}`;
  const res = await fetchFn(`${baseUrl}${path}`, { method, headers, body: JSON.stringify(body) });
  if (!res.ok) throw await toApiError(res);
  return (await res.json()) as T;
}

async function toApiError(res: Response): Promise<ApiError> {
  let detail = res.statusText;
  try {
    const body = (await res.json()) as { detail?: string; title?: string };
    detail = body.detail ?? body.title ?? detail;
  } catch {
    /* not JSON */
  }
  return new ApiError(res.status, `${res.status}: ${detail}`);
}
