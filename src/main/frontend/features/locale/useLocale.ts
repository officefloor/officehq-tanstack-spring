import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import { useSession } from '../session/useSession';

export type Locale = 'en' | 'de';
export const LOCALES: Locale[] = ['en', 'de'];

const localeKey = (user: string | null | undefined) => ['locale', user ?? ''];

/** The signed-in user's locale (saved per user on the server); 'en' until known or when signed out. */
export function useLocale(): Locale {
  const { data: session } = useSession();
  const user = session?.user;
  const { data } = useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJson<{ locale: Locale }>('/api/session/locale'),
    enabled: !!user,
  });
  return data?.locale ?? 'en';
}

/** Save the signed-in user's locale. */
export function useSaveLocale(user: string | null | undefined) {
  return useMutation({
    mutationFn: (locale: Locale) => putJson<{ locale: Locale }>('/api/session/locale', { locale }),
    onSuccess: (saved) => {
      queryClient.setQueryData(localeKey(user), saved);
    },
  });
}

const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/**
 * A figure as shown under a locale. Only text that is wholly a number with two decimals changes:
 * under 'de' it is shown as 1.234,56; under 'en' (and for anything else) it is left as it is.
 */
export function figure(text: string, locale: Locale): string {
  if (locale !== 'de') return text;
  const m = FIGURE.exec(text);
  if (!m) return text;
  const whole = m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${m[1]}${whole},${m[3]}`;
}

/** A formatter of on-screen figures for the signed-in user's locale. */
export function useFigure(): (text: string) => string {
  const locale = useLocale();
  return (text: string) => figure(text, locale);
}
