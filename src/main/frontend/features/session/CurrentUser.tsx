import { useState } from 'react';
import { useCurrentSheet, useCurrentUser } from './useSession';
import { LOCALES, useLocale, useSaveLocale } from '../locale/useLocale';
import type { Locale } from '../locale/useLocale';

/** The signed-in name, with a way to sign out. */
export function CurrentUser() {
  const [user, setUser] = useCurrentUser();
  const [, setSheet] = useCurrentSheet();
  return (
    <>
      <p>
        Signed in as <strong data-testid="current-user">{user}</strong>{' '}
        <button
          type="button"
          data-testid="signout"
          onClick={() => {
            setSheet(undefined);
            setUser(undefined);
          }}
        >
          Sign out
        </button>
      </p>
      {user && <UserLocale key={user} user={user} />}
    </>
  );
}

/** The signed-in user's locale: how figures are shown to them (en unless chosen). */
function UserLocale({ user }: { user: string }) {
  const current = useLocale();
  const save = useSaveLocale(user);
  const [chosen, setChosen] = useState<Locale | undefined>(undefined);
  return (
    <p>
      Locale: <strong data-testid="user-locale-current">{current}</strong>{' '}
      <select
        data-testid="user-locale"
        value={chosen ?? current}
        onChange={(e) => {
          save.reset();
          setChosen(e.target.value as Locale);
        }}
      >
        {LOCALES.map((l) => (
          <option key={l} value={l}>{l}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="user-locale-save"
        disabled={save.isPending}
        onClick={() => save.mutate(chosen ?? current, { onSuccess: () => setChosen(undefined) })}
      >
        Save locale
      </button>
      {save.isError && <span data-testid="user-locale-error"> Could not save the locale.</span>}
    </p>
  );
}
