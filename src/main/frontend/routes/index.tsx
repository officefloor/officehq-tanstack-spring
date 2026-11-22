import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { SheetPicker } from '../features/session/SheetPicker';
import { UserLocalePicker } from '../features/locale/UserLocalePicker';
import { useCurrentSheet, useCurrentUser } from '../features/session/session';
import { SheetPanels } from '../slots/defs/sheetPanels';

// The one screen: sign in, then load a sheet; per-sheet features fill the SheetPanels region.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const [user, setUser] = useCurrentUser();
  const [sheet] = useCurrentSheet();

  if (!user) {
    return <SignIn />;
  }
  return (
    <>
      <p>
        Signed in as <strong data-testid="current-user">{user}</strong>{' '}
        <button type="button" data-testid="signout" onClick={() => setUser(undefined)}>
          Sign out
        </button>
      </p>
      <UserLocalePicker key={user} user={user} />
      <SheetPicker user={user} />
      {sheet ? (
        <SheetPanels.Slot key={sheet} user={user} sheet={sheet} />
      ) : (
        <p data-testid="home-empty">Load a sheet to begin.</p>
      )}
    </>
  );
}
