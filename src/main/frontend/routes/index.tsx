import { createFileRoute } from '@tanstack/react-router';
import { HomeTop } from '../slots/defs/homeTop';
import { HomeMain } from '../slots/defs/homeMain';
import { useSheet } from '../features/sheet/sheet';

// The home page: the one screen. Its top region (sign-in, sheet chooser) and its body (the loaded
// sheet's content) are filled by features.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const sheet = useSheet();
  return (
    <>
      <HomeTop.Slot />
      {sheet.data ? <HomeMain.Slot sheetId={sheet.data.id} /> : <p data-testid="home-empty">Nothing here yet.</p>}
    </>
  );
}
