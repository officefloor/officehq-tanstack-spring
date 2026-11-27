// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A request the server refused, with its HTTP status. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

// The as-of date of this screen (yyyy-mm-dd; '' when none): every request carries it, so the server
// answers every read as the sheet stood then and refuses every change. Set by features/sheet/asOf.
let asOf = '';

export function requestAsOf(): string {
  return asOf;
}

export function setRequestAsOf(date: string): void {
  asOf = date;
}

async function send<T>(path: string, init?: RequestInit, live = false): Promise<T> {
  const headers = new Headers(init?.headers);
  if (asOf !== '' && !live) headers.set('X-As-Of', asOf);
  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string): Promise<T> {
  return send<T>(path);
}

/** A read of the sheet as it stands now, whatever this screen's as-of date. */
export function getJsonLive<T>(path: string): Promise<T> {
  return send<T>(path, undefined, true);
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
