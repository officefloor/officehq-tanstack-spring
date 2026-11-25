import { useCallback } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/useSession';

/** The locales a user may choose, in the order they are offered. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

export const localeKey = (user: string) => ['user', user, 'locale'] as const;

const localePath = (user: string) => `/api/users/${encodeURIComponent(user)}/locale`;

/** The signed-in user's locale (en unless chosen; en while it loads). Kept per user, not per sheet. */
export function useLocale(): Locale {
  const [user] = useCurrentUser();
  const locale = useQuery({
    queryKey: localeKey(user ?? ''),
    queryFn: () => getJson<{ locale: Locale }>(localePath(user ?? ''), { live: true }),
    enabled: !!user,
  });
  return locale.data?.locale ?? 'en';
}

/** Saves the signed-in user's locale. */
export function useSaveLocale(user: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (locale: Locale) => putJson<{ locale: Locale }>(localePath(user), { locale }),
    onSuccess: (saved) => qc.setQueryData(localeKey(user), saved),
  });
}

const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/**
 * Shows a figure in a locale: under de, a text that is wholly a number with two decimals reads
 * 1.234,56 (a dot every three digits, a comma before the decimals); anything else, and every text
 * under en, is shown as it is.
 */
export function showFigure(text: string, locale: Locale): string {
  if (locale !== 'de') return text;
  const m = FIGURE.exec(text);
  if (!m) return text;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${m[3]}`;
}

/** The figure formatter for the signed-in user's locale (see {@link showFigure}). Screen only: never for exports. */
export function useFigure(): (text: string | number | null | undefined) => string {
  const locale = useLocale();
  return useCallback((text) => (text == null ? '' : showFigure(String(text), locale)), [locale]);
}
