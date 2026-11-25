import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { CurrentUser } from '../features/session/CurrentUser';
import { SheetPicker } from '../features/sheet/SheetPicker';
import { useCurrentSheet, useCurrentUser } from '../features/session/useSession';
import { SheetBody } from '../slots/defs/sheetBody';

// The one screen: sign in by name, then choose a sheet by id. Everything per sheet renders in the
// sheet.body slot, keyed by the sheet id so a newly loaded sheet starts from fresh state.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  if (!user) return <SignIn />;
  return (
    <>
      <CurrentUser />
      <SheetPicker />
      {!sheet && <p data-testid="home-empty">No sheet loaded yet.</p>}
      {sheet && (
        <section data-testid="sheet">
          <SheetBody.Slot key={sheet} sheetId={sheet} user={user} />
        </section>
      )}
    </>
  );
}
