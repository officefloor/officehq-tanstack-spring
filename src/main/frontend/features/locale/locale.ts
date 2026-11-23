import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The locales a user may choose; 'en' unless chosen. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];
export const DEFAULT_LOCALE: Locale = 'en';

export type LocaleView = { locale: Locale };

/** The query key for a user's locale; loading the sheet resets everything under ['sheet', id]. */
export const localeKey = (sheetId: string, user: string) => ['sheet', sheetId, 'locale', user] as const;

/** The signed-in user's saved locale on the sheet. */
export function useLocale(sheetId: string, user: string) {
  return useQuery({
    queryKey: localeKey(sheetId, user),
    queryFn: () =>
      getJson<LocaleView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/locale?user=${encodeURIComponent(user)}`,
      ),
  });
}

/** A figure: a number with two decimals, the whole of a piece of text (spaces around allowed). */
const FIGURE = /^(\s*)(-?)(\d+)\.(\d{2})(\s*)$/;

/** A figure as the locale shows it: under 'de' a dot every three digits and a comma before the
 *  decimals (1234.56 -> 1.234,56); under 'en' as it is. Any other text is returned unchanged. */
export function showFigure(text: string, locale: Locale): string {
  if (locale !== 'de') return text;
  const m = FIGURE.exec(text);
  if (!m) return text;
  const [, lead, sign, whole, cents, trail] = m;
  return `${lead}${sign}${whole.replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${cents}${trail}`;
}
