import { useEffect, useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../api/once';
import { LOCALES, localeKey, saveLocale, useLocale } from './locale';

/** The signed-in user's locale: a select and a save button; the locale in force shows beside it.
 *  Saved per user (not per sheet); choosing one writes nothing to the audit file. */
export function LocalePicker({ user }: { user: string }) {
  const current = useLocale();
  const [choice, setChoice] = useState<string>(current);
  useEffect(() => setChoice(current), [current]);
  const queryClient = useQueryClient();
  const save = useMutation({
    mutationFn: (l: string) => saveLocale(user, l),
    onSuccess: (r) => queryClient.setQueryData(localeKey(user), r),
  });
  const submitOnce = useSubmitOnce();
  return (
    <span>
      <label>
        Locale{' '}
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
        </select>
      </label>{' '}
      <button
        type="button"
        data-testid="user-locale-save"
        disabled={save.isPending}
        onClick={() => submitOnce(() => save.mutateAsync(choice))}
      >
        Save locale
      </button>{' '}
      in force: <strong data-testid="user-locale-current">{current}</strong>
      {save.isError && (
        <span data-testid="user-locale-error" role="alert">
          Choose en or de.
        </span>
      )}
    </span>
  );
}
