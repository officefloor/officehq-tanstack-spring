import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { AppHeader } from '../../slots/defs/appHeader';
import { useSingleMutation } from '../../query/useSingleMutation';
import { useCurrentUser } from '../session/session';
import { localiseFigures } from './figures';
import { LOCALES, localeKey, putUserLocale, useUserLocale } from './localeQuery';
import type { Locale } from './localeQuery';

// The signed-in user's locale: a select and a save button, saved per user (not audited). Under it
// every figure the screen shows this user is localised (see figures.ts).
function UserLocale() {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const current = useUserLocale(user);
  const locale: Locale = current.data?.locale ?? 'en';
  const [choice, setChoice] = useState<Locale | ''>('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!user) return;
    return localiseFigures(document.body, locale);
  }, [user, locale]);

  const save = useSingleMutation({
    mutationFn: (l: Locale) => putUserLocale(l, user),
    onSuccess: (saved) => {
      queryClient.setQueryData(localeKey(user), saved);
      setChoice('');
    },
    onError: () => setError('The locale could not be saved.'),
  });

  if (!user) return null;
  return (
    <div>
      <label>
        Locale{' '}
        <select
          data-testid="user-locale"
          value={choice || locale}
          onChange={(e) => {
            setChoice(e.target.value as Locale);
            setError('');
          }}
        >
          {LOCALES.map((l) => (
            <option key={l} value={l}>
              {l}
            </option>
          ))}
        </select>
      </label>{' '}
      <button
        type="button"
        data-testid="user-locale-save"
        disabled={save.isPending || !current.data}
        onClick={() => {
          setError('');
          save.mutate(choice || locale);
        }}
      >
        Save
      </button>{' '}
      <span data-testid="user-locale-current">{current.data ? locale : ''}</span>
      {error && (
        <span data-testid="user-locale-error" role="alert">
          {error}
        </span>
      )}
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 1, Component: UserLocale });
