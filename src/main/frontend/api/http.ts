// The app's fetch surface. A non-2xx REJECTS, so useQuery/useMutation surface the failure instead
// of a silent `if (res.ok)` that leaves the UI showing stale data.
/** A non-2xx response, carrying its status so a screen can tell a conflict from bad input. */
export class HttpError extends Error {
  constructor(message: string, readonly status: number) {
    super(message);
  }
}

/** The as-of date this screen shows the sheet as of ('' when none). It lives in the URL, as `asof`
 *  (see features/asof), so it belongs to this user's screen only. */
export function currentAsOf(): string {
  const raw = new URLSearchParams(window.location.search).get('asof') ?? '';
  // The router writes search values as JSON, so a string may come quoted.
  return raw.replace(/^"(.*)"$/, '$1');
}

async function send<T>(path: string, init?: RequestInit, now = false): Promise<T> {
  // While an as-of date is set, every request says so: the server answers a read as the sheet
  // stood at the end of that date, and refuses every change. A read made `now` (a panel that always
  // shows the store as it is) leaves it off.
  const asOf = now ? '' : currentAsOf();
  if (asOf !== '') {
    init = { ...init, headers: { ...(init?.headers as Record<string, string> | undefined), 'X-As-Of': asOf } };
  }
  const res = await fetch(path, init);
  if (!res.ok) {
    throw new HttpError(`${init?.method ?? 'GET'} ${path} -> ${res.status}`, res.status);
  }
  return res.status === 204 ? (undefined as T) : ((await res.json()) as T);
}

export function getJson<T>(path: string, headers?: Record<string, string>): Promise<T> {
  return send<T>(path, { headers });
}

/** A read of the store as it holds it now, whatever as-of date the screen shows. */
export function getJsonNow<T>(path: string, headers?: Record<string, string>): Promise<T> {
  return send<T>(path, { headers }, true);
}

export function postJson<T>(path: string, body: unknown, headers?: Record<string, string>): Promise<T> {
  return send<T>(path, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  });
}

/** The header that carries the signed-in name on every request made for a user. */
export function asUser(user: string): Record<string, string> {
  return { 'X-User': user };
}

export function putJson<T>(path: string, body: unknown, headers?: Record<string, string>): Promise<T> {
  return send<T>(path, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', ...headers },
    body: JSON.stringify(body),
  });
}
