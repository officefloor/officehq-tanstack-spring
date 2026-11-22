import { useQuery } from '@tanstack/react-query';
import { getJsonNow } from '../../api/http';

export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

/** Query key for a user's locale: per user, not under a sheet, so it holds across sheets. */
export const localeKey = (user: string) => ['user', user, 'locale'] as const;
export const localePath = (user: string) => `/api/users/${encodeURIComponent(user)}/locale`;

/** The signed-in user's saved locale ('en' unless they chose otherwise). */
export function useUserLocale(user: string) {
  return useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJsonNow<{ locale: Locale }>(localePath(user)),
  });
}

// A figure is a cell whose whole text is a number with two decimals, as the server sends it.
const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/** A figure as the locale shows it: under 'de' 1234.56 reads 1.234,56; under 'en' it is unchanged. */
export function formatFigure(text: string, locale: Locale): string {
  if (locale !== 'de') return text;
  const m = FIGURE.exec(text.trim());
  if (!m) return text;
  const whole = m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${m[1]}${whole},${m[3]}`;
}

export const isFigure = (text: string) => FIGURE.test(text.trim());
