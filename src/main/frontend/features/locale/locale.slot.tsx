import { useEffect, useState } from 'react';
import { AppNav } from '../../slots/defs/appNav';
import { useSession } from '../session/useSession';
import { LOCALES, useLocale, useSaveLocale, type Locale } from './useLocale';

// The signed-in user's locale: choose it and save it. It decides how figures are shown to them.
function LocalePicker() {
  const { data } = useSession();
  const user = data?.user;
  const current = useLocale();
  const [chosen, setChosen] = useState<Locale>(current);
  const save = useSaveLocale(user);
  useEffect(() => setChosen(current), [current]);
  if (!user) return null;
  return (
    <span>
      {' '}Locale{' '}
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
      </select>{' '}
      <button type="button" data-testid="user-locale-save" disabled={save.isPending} onClick={() => save.mutate(chosen)}>
        Save
      </button>{' '}
      (<span data-testid="user-locale-current">{current}</span>)
      {save.isError && (
        <span role="alert" data-testid="user-locale-error">
          {' '}Could not save the locale.
        </span>
      )}
    </span>
  );
}

export const contribution = AppNav.fill({ order: 110, Component: LocalePicker });
