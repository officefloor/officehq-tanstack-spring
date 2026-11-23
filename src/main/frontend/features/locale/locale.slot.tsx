import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { DEFAULT_LOCALE, LOCALES, localeKey, useLocale } from './locale';
import type { Locale, LocaleView } from './locale';
import { showFiguresIn } from './figures';

/** The signed-in user's locale: shown, chosen and saved; every figure on the screen follows it. */
function UserLocale({ sheetId, user }: { sheetId: string; user: string }) {
  const saved = useLocale(sheetId, user);
  const current: Locale = saved.data?.locale ?? DEFAULT_LOCALE;
  const [chosen, setChosen] = useState<Locale | ''>('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  // Every figure on the screen is shown in the saved locale.
  useEffect(() => showFiguresIn(document.body, current), [current]);

  const save = useMutation({
    mutationFn: (locale: Locale) =>
      putJson<LocaleView>(`/api/sheets/${encodeURIComponent(sheetId)}/locale`, { user, locale }),
    onSuccess: (view) => {
      queryClient.setQueryData(localeKey(sheetId, user), view);
      setChosen('');
    },
    onError: () => setError('That locale could not be saved.'),
  });

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    once(() => save.mutateAsync(chosen === '' ? current : chosen));
  };

  return (
    <section data-testid="user-locale-panel">
      <form onSubmit={submit}>
        <label>
          Locale{' '}
          <select
            data-testid="user-locale"
            value={chosen === '' ? current : chosen}
            onChange={(e) => {
              setChosen(e.target.value as Locale);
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
          Save locale
        </button>{' '}
        Current: <strong data-testid="user-locale-current">{saved.data ? current : ''}</strong>
      </form>
      {error && (
        <p role="alert" data-testid="user-locale-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: UserLocale });
