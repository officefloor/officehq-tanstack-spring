import { useCallback } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJsonLive } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** The locales a user may choose; figures are shown in their own form under each. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

export const localeKey = (user: string) => ['user', user, 'locale'] as const;

/** The signed-in user's locale, kept per user (not per sheet); en until it is read or when none was chosen. */
export function useLocale(): Locale {
  const [user] = useCurrentUser();
  const q = useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJsonLive<{ locale: Locale }>(`/api/users/${encodeURIComponent(user)}/locale`),
    enabled: user !== '',
  });
  return q.data?.locale ?? 'en';
}

const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/**
 * A value as the screen shows it under a locale: a figure (its whole text a number with two
 * decimals) is shown under de as 1.234,56; under en, and anything that is not such a figure, as is.
 */
export function formatFigure<T>(value: T, locale: Locale): T | string {
  if (locale === 'en' || (typeof value !== 'string' && typeof value !== 'number')) return value;
  const m = FIGURE.exec(String(value));
  if (!m) return value;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${m[3]}`;
}

/** A formatter of figures for the signed-in user's locale: every figure shown on screen goes through it. */
export function useFig() {
  const locale = useLocale();
  return useCallback(<T,>(value: T) => formatFigure(value, locale), [locale]);
}
