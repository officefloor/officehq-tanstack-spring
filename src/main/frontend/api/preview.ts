// The preview date of this screen (yyyy-mm-dd), or '' when none is set. It lives in the URL
// (`preview`, see features/preview); every read this screen sends carries it, so the server shows
// the sheet's current records as if its today were that date. Changes are sent as usual and use
// the sheet's real today.
export const PREVIEW_PARAM = 'preview';
export const PREVIEW_HEADER = 'X-Preview';

export function currentPreview(): string {
  const raw = new URLSearchParams(window.location.search).get(PREVIEW_PARAM) ?? '';
  // The router may keep a search value JSON-quoted.
  return raw.replace(/^"|"$/g, '').trim();
}
