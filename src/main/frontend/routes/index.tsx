import { createFileRoute } from '@tanstack/react-router';
import { SignIn } from '../features/session/SignIn';
import { SheetPicker } from '../features/session/SheetPicker';
import { useCurrentUser, useSheetParam } from '../features/session/session';
import { LocalePicker } from '../features/locale/LocalePicker';

// The one screen. Sign in first; then choose a sheet, under which everything else is kept.
export const Route = createFileRoute('/')({
  component: Home,
});

function Home() {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  if (user === '') return <SignIn />;
  return (
    <>
      <p>
        Signed in as <strong data-testid="current-user">{user}</strong>
      </p>
      <LocalePicker />
      <SheetPicker />
      {sheet === '' && <p data-testid="home-empty">Nothing here yet.</p>}
    </>
  );
}
