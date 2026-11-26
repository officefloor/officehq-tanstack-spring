import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { LOCALES, localeKey, useLocale, type Locale } from './useLocale';

// The signed-in user's locale: choose one and save it. Saved per user; nothing is audited.
export function LocaleSelect({ user }: { user: string }) {
  const locale = useLocale(user);
  const current = locale.data?.locale;
  const [chosen, setChosen] = useState<Locale>('en');
  const queryClient = useQueryClient();
  useEffect(() => {
    if (current) setChosen(current);
  }, [current]);

  const save = useSingleFlightMutation({
    mutationFn: (l: Locale) =>
      putJson<{ locale: Locale }>(`/api/users/${encodeURIComponent(user)}/locale`, { locale: l }),
    onSuccess: (data) => queryClient.setQueryData(localeKey(user), data),
  });

  return (
    <p>
      <label>
        Locale{' '}
        <select
          data-testid="user-locale"
          value={chosen}
          onChange={(e) => {
            setChosen(e.target.value as Locale);
            save.reset();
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
        disabled={save.isPending}
        onClick={() => {
          save.reset();
          save.mutate(chosen);
        }}
      >
        Save locale
      </button>{' '}
      Current: <span data-testid="user-locale-current">{current ?? ''}</span>
      {save.isError && (
        <span role="alert" data-testid="user-locale-error">
          {' '}
          That locale could not be saved.
        </span>
      )}
    </p>
  );
}
