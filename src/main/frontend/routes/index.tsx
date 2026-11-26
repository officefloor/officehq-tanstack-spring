import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { SheetLoader } from '../features/sheet/SheetLoader';
import { useCurrentSheet, useCurrentUser } from '../features/session/useSession';
import { SheetBody } from '../slots/defs/sheetBody';

// The one screen. Sign in first; then choose a sheet; everything else is kept per sheet and
// contributed to the sheet body region.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();

  if (user === '') {
    return <SignIn />;
  }
  return (
    <>
      <p>
        Signed in as <strong data-testid="current-user">{user}</strong>
      </p>
      <SheetLoader />
      {sheet !== '' ? (
        <SheetBody.Slot key={sheet} sheetId={sheet} user={user} />
      ) : (
        <p data-testid="home-empty">Load a sheet to begin.</p>
      )}
    </>
  );
}
