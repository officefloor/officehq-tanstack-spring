// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A request the server answered with a non-2xx status. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function send<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await fetch(path, init);
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

// The as-of date this screen shows the sheet as of ('' for none). It travels with every request in
// the X-As-Of header: the server answers a read as the sheet stood at the end of that date and
// refuses every change. Set by the as-of control (features/asof) from the URL search param `asof`.
let asOfDate = '';

export function setRequestAsOf(date: string): void {
  asOfDate = date;
}

// The preview date this screen shows the sheet's figures as of ('' for none). It travels with every
// read in the X-Preview header: the server answers it over the sheet's current records as if the
// sheet's today were that date. Changes still use the sheet's real today. Set by the preview
// control (features/preview) from the URL search param `preview`.
let previewDate = '';

export function setRequestPreview(date: string): void {
  previewDate = date;
}

export function requestPreview(): string {
  return previewDate;
}

// The signed-in name travels with every request in the X-User header (there is no password).
function userHeader(user?: string): Record<string, string> {
  const headers: Record<string, string> = user ? { 'X-User': user } : {};
  if (asOfDate) headers['X-As-Of'] = asOfDate;
  if (previewDate) headers['X-Preview'] = previewDate;
  return headers;
}

/** A read as this screen shows the sheet, but with its real today (no preview date). */
export function getJsonUnpreviewed<T>(path: string, user?: string): Promise<T> {
  const headers: Record<string, string> = user ? { 'X-User': user } : {};
  if (asOfDate) headers['X-As-Of'] = asOfDate;
  return send<T>(path, { headers });
}

export function getJson<T>(path: string, user?: string): Promise<T> {
  return send<T>(path, { headers: userHeader(user) });
}

/** A read of the store as it holds the sheet now, whatever as-of date this screen shows. */
export function getJsonCurrent<T>(path: string, user?: string): Promise<T> {
  return send<T>(path, { headers: user ? { 'X-User': user } : {} });
}

export function postJson<T>(path: string, body: unknown, user?: string): Promise<T> {
  return send<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...userHeader(user) },
    body: JSON.stringify(body),
  });
}

export function putJson<T>(path: string, body: unknown, user?: string): Promise<T> {
  return send<T>(path, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', ...userHeader(user) },
    body: JSON.stringify(body),
  });
}

export function deleteJson<T>(path: string, user?: string): Promise<T> {
  return send<T>(path, { method: 'DELETE', headers: userHeader(user) });
}
