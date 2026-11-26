import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The locales a user can choose; en unless they chose another. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

export const localeKey = (user: string) => ['user', user, 'locale'] as const;

// The signed-in user's locale, as the store holds it. Keyed by user (not sheet): it is theirs on
// every sheet.
export function useLocale(user: string) {
  return useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJson<{ locale: Locale }>(`/api/users/${encodeURIComponent(user)}/locale`),
    enabled: user !== '',
  });
}
