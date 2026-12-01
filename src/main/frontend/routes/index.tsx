import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { useSession } from '../features/session/useSession';
import { SheetPicker } from '../features/sheet/SheetPicker';
import { useActiveSheet } from '../features/sheet/useSheet';
import { SheetView } from '../slots/defs/sheetView';

// The one screen. Sign in by name first; then load a sheet by id, and the sheet's content (the
// sheet.view region, filled by features) shows for it.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const session = useSession();
  const [sheetId] = useActiveSheet();

  if (session.isPending) return <p data-testid="home-loading">Loading…</p>;
  if (!session.data?.user) return <SignIn />;

  return (
    <>
      <SheetPicker />
      {sheetId ? (
        <section data-testid="sheet-view" key={sheetId}>
          <SheetView.Slot sheetId={sheetId} />
        </section>
      ) : (
        <p data-testid="home-empty">Nothing here yet.</p>
      )}
    </>
  );
}
