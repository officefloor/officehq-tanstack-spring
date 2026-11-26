// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
import { AS_OF_HEADER, currentAsOf } from './asOf';
import { PREVIEW_HEADER, currentPreview } from './preview';

/** A non-2xx response, carrying its status so a form can tell why it was refused. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function send<T>(path: string, init?: RequestInit, live = false, at?: string): Promise<T> {
  const asOf = at ?? (live ? '' : currentAsOf());
  const headers = new Headers(init?.headers);
  if (asOf) headers.set(AS_OF_HEADER, asOf);
  // A preview date applies to every read from this screen (live ones too) unless it is read as of a date.
  const preview = asOf ? '' : currentPreview();
  if (preview && (init?.method ?? 'GET') === 'GET') headers.set(PREVIEW_HEADER, preview);
  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

/**
 * Reads `path`; a `live` read ignores the screen's as-of date (see api/liveReads), and one given
 * `asOf` (yyyy-mm-dd) reads the sheet as it stood at the end of that day instead of the screen's.
 */
export function getJson<T>(path: string, options?: { live?: boolean; asOf?: string }): Promise<T> {
  return send<T>(path, undefined, options?.live ?? false, options?.asOf);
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
