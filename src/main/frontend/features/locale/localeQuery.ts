import { useQuery } from '@tanstack/react-query';
import { getJsonCurrent, putJson } from '../../api/http';

export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

// Kept per user (not under a sheet's key): the locale is the user's, whichever sheet is loaded.
export const localeKey = (user: string) => ['user', user, 'locale'] as const;

/** The signed-in user's locale ('en' unless they chose another). */
export function useUserLocale(user: string) {
  return useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJsonCurrent<{ locale: Locale }>('/api/user/locale', user),
    enabled: user !== '',
  });
}

/** Save the signed-in user's locale. */
export function putUserLocale(locale: Locale, user: string) {
  return putJson<{ locale: Locale }>('/api/user/locale', { locale }, user);
}
