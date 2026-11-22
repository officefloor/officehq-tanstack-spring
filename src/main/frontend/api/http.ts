// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A non-2xx response; `status` lets a form tell a refusal (e.g. 409) from other failures. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

/**
 * The as-of date this screen shows the sheet as of ('' when none). It lives in the URL (`asof`) and
 * goes with every request, so every read is answered as of that date and every change is refused.
 */
export function currentAsOf(): string {
  return new URLSearchParams(window.location.search).get('asof')?.replace(/^"|"$/g, '') ?? '';
}

/**
 * The preview date of this screen ('' when none). It lives in the URL (`preview`) and goes with
 * every read, so every figure is worked out as if the sheet's today were that date; changes never
 * carry it, so they use the sheet's real today.
 */
export function currentPreview(): string {
  return new URLSearchParams(window.location.search).get('preview')?.replace(/^"|"$/g, '') ?? '';
}

async function send<T>(path: string, init?: RequestInit, previewed = true): Promise<T> {
  const asOf = currentAsOf();
  const headers = new Headers(init?.headers);
  if (asOf) headers.set('X-As-Of', asOf);
  const preview = currentPreview();
  const read = (init?.method ?? 'GET').toUpperCase() === 'GET';
  if (preview && read && previewed) headers.set('X-Preview', preview);
  const res = await fetch(path, { ...init, headers });
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string): Promise<T> {
  return send<T>(path);
}

/** A read with this screen's as-of date but not its preview date: the sheet's real today. */
export function getJsonUnpreviewed<T>(path: string): Promise<T> {
  return send<T>(path, undefined, false);
}

/** A read answered from the sheet as the store holds it now, whatever as-of date the screen shows. */
export async function getJsonNow<T>(path: string): Promise<T> {
  const res = await fetch(path);
  if (!res.ok) {
    throw new HttpError(`GET ${path} -> ${res.status}`, res.status);
  }
  return (await res.json()) as T;
}

/** A read answered from the sheet as it stood at the end of the date (YYYY-MM-DD), that date as its today. */
export async function getJsonAsOf<T>(path: string, asOf: string): Promise<T> {
  const res = await fetch(path, { headers: { 'X-As-Of': asOf } });
  if (!res.ok) {
    throw new HttpError(`GET ${path} -> ${res.status}`, res.status);
  }
  return (await res.json()) as T;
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

/**
 * Downloads a file the server builds, as a read sent with this screen's as-of and preview dates:
 * while an as-of date is set the file holds the sheet's records as of that date, and while a preview
 * date is set its figures are worked out as if the sheet's today were that date.
 */
export async function downloadFile(path: string, filename: string): Promise<void> {
  const asOf = currentAsOf();
  const preview = currentPreview();
  const headers: Record<string, string> = {};
  if (asOf) headers['X-As-Of'] = asOf;
  if (preview) headers['X-Preview'] = preview;
  const res = await fetch(path, { headers });
  if (!res.ok) {
    throw new HttpError(`GET ${path} -> ${res.status}`, res.status);
  }
  const url = URL.createObjectURL(await res.blob());
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 0);
}
