import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { AppHeader } from '../../slots/defs/appHeader';
import { putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { LOCALES, localeKey, useLocale } from './locale';
import type { Locale } from './locale';

// The signed-in user's locale: chosen here, saved for the user (whatever the sheet), not audited.
function UserLocale() {
  const [user] = useCurrentUser();
  const current = useLocale();
  const [choice, setChoice] = useState<Locale | ''>('');
  const queryClient = useQueryClient();
  const save = useMutation({
    mutationFn: (locale: Locale) =>
      putJson<{ locale: Locale }>(`/api/users/${encodeURIComponent(user)}/locale`, { locale }),
    onSuccess: (saved) => {
      queryClient.setQueryData(localeKey(user), saved);
      setChoice('');
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave(choice === '' ? current : choice);
  };

  return (
    <form data-testid="user-locale-form" onSubmit={submit}>
      <select
        data-testid="user-locale"
        value={choice === '' ? current : choice}
        onChange={(e) => {
          setChoice(e.target.value as Locale);
          save.reset();
        }}
      >
        {LOCALES.map((l) => (
          <option key={l} value={l}>
            {l}
          </option>
        ))}
      </select>
      <button type="submit" data-testid="user-locale-save" disabled={save.isPending}>
        Save locale
      </button>
      {save.isError && <span data-testid="user-locale-error">The locale could not be saved.</span>}{' '}
      Locale <strong data-testid="user-locale-current">{current}</strong>
    </form>
  );
}

export const contribution = AppHeader.fill({ order: 5, Component: UserLocale });
