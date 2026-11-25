import { useCurrentSheet, useCurrentUser } from './useSession';

/** The signed-in name, with a way to sign out. */
export function CurrentUser() {
  const [user, setUser] = useCurrentUser();
  const [, setSheet] = useCurrentSheet();
  return (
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
  );
}
