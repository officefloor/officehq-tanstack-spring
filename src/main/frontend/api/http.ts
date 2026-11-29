import { AS_OF_HEADER, getAsOf } from './asOf';
import { PREVIEW_HEADER, getPreview } from './preview';

// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
// The error a non-2xx response rejects with, carrying its HTTP status.
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

async function send<T>(path: string, init?: RequestInit, live = false): Promise<T> {
  // A screen set to an as-of date says so with every request: reads answer as of then, changes are refused. A live
  // read (see liveReads.ts) asks for the store's figures now.
  const asOf = live ? '' : getAsOf();
  // A screen set to a preview date says so with every read (never with a change, which uses the sheet's real today).
  const preview = live || (init?.method ?? 'GET') !== 'GET' ? '' : getPreview();
  const headers: Record<string, string> = { ...(init?.headers as Record<string, string>) };
  if (asOf !== '') headers[AS_OF_HEADER] = asOf;
  if (preview !== '') headers[PREVIEW_HEADER] = preview;
  const res = await fetch(path, asOf === '' && preview === '' ? init : { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

/** `live`: ignore the screen's as-of date (the store's figures now). */
export function getJson<T>(path: string, live = false): Promise<T> {
  return send<T>(path, undefined, live);
}

export function postJson<T>(path: string, body: unknown): Promise<T> {
  return send<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}

export function deleteJson<T>(path: string): Promise<T> {
  return send<T>(path, { method: 'DELETE' });
}

export function putJson<T>(path: string, body: unknown): Promise<T> {
  return send<T>(path, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
}
