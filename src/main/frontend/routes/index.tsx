import { createFileRoute } from '@tanstack/react-router';
import { HomePage } from '../slots/defs/homePage';
import { useSheetId } from '../features/sheet/sheet.slot';
import { useSession } from '../features/session/session';

// The home page: the active sheet's panels, each contributed to the home.page slot. A page is a
// file under routes/ — `createFileRoute('<its url>')` — with its nav link under features/.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const session = useSession();
  const sheet = useSheetId();
  if (!session.data?.user || sheet === '') {
    return <p data-testid="home-empty">Nothing here yet.</p>;
  }
  return <HomePage.Slot key={sheet} sheet={sheet} />;
}
