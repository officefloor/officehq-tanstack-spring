import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { LOCALES, localeKey, localePath, useUserLocale } from './locale';
import type { Locale } from './locale';
import { LocaleFigures } from './LocaleFigures';

/** The signed-in user's locale: chosen here, saved per user, and applied to every figure shown. */
export function UserLocalePicker({ user }: { user: string }) {
  const queryClient = useQueryClient();
  const current = useUserLocale(user);
  const saved: Locale = current.data?.locale ?? 'en';
  const [choice, setChoice] = useState<Locale>(saved);
  const [error, setError] = useState('');
  useEffect(() => setChoice(saved), [saved]);

  const save = useMutation({
    mutationFn: (locale: Locale) => putJson<{ locale: Locale }>(localePath(user), { locale }),
    onSuccess: (view) => queryClient.setQueryData(localeKey(user), view),
    onError: () => setError('That locale could not be saved.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    save.mutate(choice);
  };

  return (
    <form onSubmit={submit} data-testid="user-locale-form">
      <label>
        Locale{' '}
        <select
          data-testid="user-locale"
          value={choice}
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
      <button type="submit" data-testid="user-locale-save" disabled={save.isPending}>
        Save
      </button>{' '}
      {current.isSuccess && (
        <span>
          Current: <strong data-testid="user-locale-current">{saved}</strong>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="user-locale-error">
          {error}
        </p>
      )}
      <LocaleFigures locale={saved} />
    </form>
  );
}
