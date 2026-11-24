import { useQuery } from '@tanstack/react-query';
import { asUser, getJsonNow, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** The locales a user may choose. A user's locale only changes how the screen shows figures. */
export const LOCALES = ['en', 'de'] as const;
export type Locale = (typeof LOCALES)[number];

export const localeKey = (user: string) => ['user-locale', user] as const;

const path = '/api/session/locale';

export function saveLocale(user: string, locale: string): Promise<{ locale: Locale }> {
  return putJson<{ locale: Locale }>(path, { locale }, asUser(user));
}

/** The signed-in user's locale: 'en' unless chosen (and while it is still loading). */
export function useLocale(): Locale {
  const [user] = useCurrentUser();
  const q = useQuery({
    queryKey: localeKey(user),
    queryFn: () => getJsonNow<{ locale: Locale }>(path, asUser(user)),
    enabled: user !== '',
  });
  return user !== '' && q.data ? q.data.locale : 'en';
}

const FIGURE = /^(-?)(\d+)\.(\d{2})$/;

/** A figure as the locale shows it. Only a text that is wholly a number with two decimals is a
 *  figure; anything else is shown as it is. Under 'de', 1234.56 shows as 1.234,56. */
export function formatFigure(text: string, locale: Locale): string {
  if (locale !== 'de') return text;
  const m = FIGURE.exec(text);
  if (!m) return text;
  return `${m[1]}${m[2].replace(/\B(?=(\d{3})+(?!\d))/g, '.')},${m[3]}`;
}

/** A hook giving the formatter for the signed-in user's locale. */
export function useFigure(): (value: string | number | null | undefined) => string {
  const locale = useLocale();
  return (value) => (value == null ? '' : formatFigure(String(value), locale));
}

/** Shows a value, formatted as a figure for the signed-in user's locale when it is one. */
export function Fig({ v }: { v: string | number | null | undefined }) {
  const fig = useFigure();
  return <>{fig(v)}</>;
}
