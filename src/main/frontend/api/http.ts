// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A non-2xx response, carrying its HTTP status so a screen can tell refusals apart. */
export class HttpError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message);
  }
}

/** The screen's as-of date (YYYY-MM-DD), '' when none: sent with every request, so the server answers
 *  what it reads as the sheet stood at the end of that date and refuses every change. Kept in step
 *  with the `asof` search param by the as-of control (features/session/AsOf.tsx). */
let asOf = '';

export function setRequestAsOf(date: string): void {
  asOf = date;
}

/** The screen's preview date (YYYY-MM-DD), '' when none: sent with every request, so the server answers
 *  what it reads as if the sheet's today were that date (changes still use the real today). Kept in
 *  step with the `preview` search param by the preview control (features/session/Preview.tsx). */
let preview = '';

export function setRequestPreview(date: string): void {
  preview = date;
}

async function send<T>(path: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers);
  if (asOf !== '') headers.set('X-As-Of', asOf);
  if (preview !== '') headers.set('X-Preview', preview);
  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string): Promise<T> {
  return send<T>(path);
}

export function postJson<T>(path: string, body: unknown): Promise<T> {
  return send<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}

export function putJson<T>(path: string, body: unknown): Promise<T> {
  return send<T>(path, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}
