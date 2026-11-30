import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { useCurrentUser } from '../session/session';

/** The locales a user may choose; `en` unless they chose another. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

type LocaleView = { locale: Locale };

const localeKey = (user: string) => ['userLocale', user];
const localePath = (user: string) => `/api/users/${encodeURIComponent(user)}/locale`;

/** The signed-in user's locale, as saved; `en` until it has been read (or when none is signed in). */
export function useLocale(): Locale {
  const [user] = useCurrentUser();
  const q = useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJson<LocaleView>(localePath(user)),
    enabled: user !== '',
    staleTime: Infinity,
  });
  return q.data?.locale ?? 'en';
}

/** Save the signed-in user's locale (no audit record). */
export function useSetLocale() {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (locale: Locale) => putJson<LocaleView>(localePath(user), { locale }),
    onSuccess: (view) => client.setQueryData(localeKey(user), view),
  });
}

/** A figure: a number with exactly two decimals, as the server and the screens write it. */
const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/** Show a value in the locale: under `de` a figure (`1234.56`) is shown `1.234,56`; anything
 *  else — and every value under `en` — is shown as it is. Entries, exports and audit records keep
 *  the plain form: this is for what the screen shows only. */
export function formatFigure(value: string, locale: Locale): string {
  if (locale !== 'de') return value;
  const m = FIGURE.exec(value);
  if (!m) return value;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${m[3]}`;
}
