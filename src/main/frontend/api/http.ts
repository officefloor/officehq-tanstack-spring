import { getAsOf } from './asOf';
import { getPreview } from './preview';

// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A non-2xx response, carrying its status so a form can say why it was refused. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

/** The header that carries this screen's as-of date on every request about a sheet. */
const AS_OF_HEADER = 'X-As-Of';

/** The header that carries this screen's preview date on every read about a sheet. */
const PREVIEW_HEADER = 'X-Preview';

async function send<T>(path: string, init?: RequestInit, asOfOverride?: string): Promise<T> {
  const asOf = asOfOverride ?? getAsOf();
  const aboutSheet = (path.startsWith('/api/sheets/') && path !== '/api/sheets/load') || path.startsWith('/api/consolidated/');
  if (asOf !== '' && aboutSheet) {
    init = { ...init, headers: { ...(init?.headers as Record<string, string> | undefined), [AS_OF_HEADER]: asOf } };
  }
  // A preview applies to reads only (and not to a read asked for as of a date): every change uses the real today.
  const preview = getPreview();
  if (preview !== '' && asOf === '' && aboutSheet && (init?.method ?? 'GET') === 'GET') {
    init = { ...init, headers: { ...(init?.headers as Record<string, string> | undefined), [PREVIEW_HEADER]: preview } };
  }
  const res = await fetch(path, init);
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string): Promise<T> {
  return send<T>(path);
}

/** A read answered from the sheet as it stood at the end of the given date (its today that date), whatever
 *  this screen's own as-of date. */
export function getJsonAsOf<T>(path: string, asOf: string): Promise<T> {
  return send<T>(path, undefined, asOf);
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
