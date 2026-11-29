import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { AppBar } from '../../slots/defs/appBar';
import { sessionKey, useSession, type Session } from '../session/session';
import { LOCALES, useLocale } from './locale';

// The signed-in user's locale: how figures are shown to them (saved per user, display only).
function LocalePicker() {
  const qc = useQueryClient();
  const session = useSession();
  const locale = useLocale();
  const [choice, setChoice] = useState<string>(locale);
  useEffect(() => setChoice(locale), [locale]);
  const save = useMutation({
    mutationFn: (l: string) => putJson<Session>('/api/session/locale', { locale: l }),
    onSuccess: (s) => qc.setQueryData(sessionKey, s),
  });

  if (!session.data?.user) return null;
  return (
    <span data-testid="user-locale-form">
      {' '}Locale:{' '}
      <select
        data-testid="user-locale"
        value={choice}
        onChange={(e) => {
          setChoice(e.target.value);
          save.reset();
        }}
      >
        {LOCALES.map((l) => (
          <option key={l} value={l}>
            {l}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="user-locale-save" disabled={save.isPending} onClick={() => save.mutate(choice)}>
        Save
      </button>{' '}
      now: <strong data-testid="user-locale-current">{locale}</strong>
      {save.isError && (
        <span data-testid="user-locale-error" role="alert">
          Could not save the locale.
        </span>
      )}
    </span>
  );
}

export const contribution = AppBar.fill({ order: 5, Component: LocalePicker });
