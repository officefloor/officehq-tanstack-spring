import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { fetchActivity } from './activity';

// The sheet's activity: per user and event in its audit file, a count. It writes nothing.
function Activity({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const show = useMutation({ mutationFn: () => fetchActivity(sheetId, user) });
  const lines = show.data ?? [];

  return (
    <section data-testid="activity">
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show activity
      </button>
      {show.isError && (
        <span data-testid="activity-error" role="alert">
          The activity could not be read.
        </span>
      )}
      <ol data-testid="activity-lines">
        {lines.map((l) => (
          <li key={l} data-testid="activity-line">
            {l}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 31, Component: Activity });
