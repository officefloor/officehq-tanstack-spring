import { useCallback } from 'react';
import { useSession } from '../session/session';

export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

/** The signed-in user's locale: en unless they chose another. */
export function useLocale(): Locale {
  const session = useSession();
  return session.data?.locale === 'de' ? 'de' : 'en';
}

/** A figure as shown on the screen: a number with two decimals. */
const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/** A shown value in the given locale. Under de a figure reads 1.234,56 (a dot every three digits,
 *  a comma before the decimals); anything else — and everything under en — is shown as it is. */
export function showFigure(value: string, locale: Locale): string {
  if (locale !== 'de') return value;
  const m = FIGURE.exec(value);
  if (!m) return value;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+$)/g, '.')},${m[3]}`;
}

/** For display only: `fig(value)` shows a value in the signed-in user's locale. Entries (typed
 *  with a dot), exports and audit lines never go through this. */
export function useFigures(): (value: string | null | undefined) => string {
  const locale = useLocale();
  return useCallback((value) => (value == null ? '' : showFigure(String(value), locale)), [locale]);
}
