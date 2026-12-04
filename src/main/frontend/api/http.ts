import { getAsOf } from './asOf';
import { getPreview } from './preview';

// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A refused request: carries the HTTP status so a screen can say why it was refused. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function send<T>(path: string, init?: RequestInit, current = false, real = false): Promise<T> {
  // a screen showing the sheet as of a date says so on every request (api/asOf.ts), unless the
  // read is of the sheet as it is now
  const asOf = current ? '' : getAsOf();
  const headers = new Headers(init?.headers);
  if (asOf !== '') headers.set('X-As-Of', asOf);
  // a screen previewing a date says so on every read (api/preview.ts); a change never carries it,
  // nor a read of the sheet's real today
  const preview = current || real || (init?.method ?? 'GET') !== 'GET' ? '' : getPreview();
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

/** A read of the store as it is now, whatever as-of date the screen shows. */
export function getCurrentJson<T>(path: string): Promise<T> {
  return send<T>(path, undefined, true);
}

/** A read with the sheet's real today, whatever preview date the screen shows. */
export function getRealJson<T>(path: string): Promise<T> {
  return send<T>(path, undefined, false, true);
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
