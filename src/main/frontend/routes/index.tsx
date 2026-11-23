import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { SheetPicker } from '../features/session/SheetPicker';
import { useCurrentSheet, useCurrentUser } from '../features/session/session';
import { SheetMain } from '../slots/defs/sheetMain';

// The one screen. Sign in first; then choose a sheet; then every per-sheet feature (filled into
// the sheet.main slot) works on the active sheet.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();

  if (!user) return <SignIn />;
  return (
    <>
      <SheetPicker />
      {sheet ? (
        <SheetMain.Slot key={sheet} sheetId={sheet} user={user} />
      ) : (
        <p data-testid="home-empty">Nothing here yet.</p>
      )}
    </>
  );
}
