import { createFileRoute } from '@tanstack/react-router';
import { HomeTop } from '../slots/defs/homeTop';
import { useSheet } from '../features/sheet/sheet';

// The home page: the one screen. Its top region (sign-in, sheet chooser) is filled by features.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const sheet = useSheet();
  return (
    <>
      <HomeTop.Slot />
      {!sheet.data && <p data-testid="home-empty">Nothing here yet.</p>}
    </>
  );
}
