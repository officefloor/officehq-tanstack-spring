// The as-of date of this screen (yyyy-mm-dd), or '' when none is set. It lives in the URL
// (`asof`, see features/asof); every request this screen sends carries it, so the server reads the
// sheet as it stood then, and refuses any change while it is set.
export const AS_OF_PARAM = 'asof';
export const AS_OF_HEADER = 'X-As-Of';

export function currentAsOf(): string {
  const raw = new URLSearchParams(window.location.search).get(AS_OF_PARAM) ?? '';
  // The router may keep a search value JSON-quoted.
  return raw.replace(/^"|"$/g, '').trim();
}
