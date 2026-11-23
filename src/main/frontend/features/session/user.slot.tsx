import { AppNav } from '../../slots/defs/appNav';
import { useCurrentUser } from './session';

// The signed-in name, shown in the nav bar.
function CurrentUser() {
  const [user, setUser] = useCurrentUser();
  if (!user) return null;
  return (
    <span data-testid="session-user">
      {' '}Signed in as <strong data-testid="current-user">{user}</strong>{' '}
      <button type="button" data-testid="signout" onClick={() => setUser(undefined)}>
        Sign out
      </button>
    </span>
  );
}

export const contribution = AppNav.fill({ order: 100, Component: CurrentUser });
