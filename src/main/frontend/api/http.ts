// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A non-2xx response, carrying its HTTP status so callers can tell refusals apart. */
export class HttpError extends Error {
  constructor(
    message: string,
    readonly status: number,
  ) {
    super(message);
  }
}

/** The search-param key of this screen's as-of date (yyyy-mm-dd); absent when none is set. */
export const AS_OF = 'asOf';

/** This screen's as-of date ('' when none): sent with every request, so every read shows the sheet
 *  as it stood at the end of that date and the server refuses every change. Kept with the URL's
 *  search param of the same name (features/asof). */
let asOfDate = (() => {
  try {
    const raw = new URLSearchParams(window.location.search).get(AS_OF) ?? '';
    return raw.replace(/^"|"$/g, '');
  } catch {
    return '';
  }
})();

export function currentAsOf(): string {
  return asOfDate;
}

export function setCurrentAsOf(date: string): void {
  asOfDate = date;
}

/** The search-param key of this screen's preview date (yyyy-mm-dd); absent when none is set. */
export const PREVIEW = 'preview';

/** This screen's preview date ('' when none): sent with every read, so every figure is shown as if
 *  the sheet's today were that date; a change is never previewed (it uses the sheet's real today).
 *  Kept with the URL's search param of the same name (features/preview). */
let previewDate = (() => {
  try {
    const raw = new URLSearchParams(window.location.search).get(PREVIEW) ?? '';
    return raw.replace(/^"|"$/g, '');
  } catch {
    return '';
  }
})();

export function currentPreview(): string {
  return previewDate;
}

export function setCurrentPreview(date: string): void {
  previewDate = date;
}

async function send<T>(path: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers);
  if (asOfDate !== '') headers.set('X-As-Of', asOfDate);
  if (previewDate !== '' && (init?.method ?? 'GET') === 'GET') headers.set('X-Preview', previewDate);
  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string): Promise<T> {
  return send<T>(path);
}

/** Reads a text body (such as a CSV file) from the server. */
export async function getText(path: string): Promise<string> {
  const res = await fetch(path);
  if (!res.ok) throw new HttpError(`GET ${path} -> ${res.status}`, res.status);
  return res.text();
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
