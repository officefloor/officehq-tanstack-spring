import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// Activity: for every user and every event in the sheet's audit lines, one line
// "<user> <EVENT> <count>", sorted by user then event. Read from the audit file on each show.

function Activity() {
  const [sheet] = useCurrentSheet();
  // nothing shown for each sheet loaded
  return <ActivityPanel key={sheet} />;
}

function ActivityPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/activity`),
  });

  if (!user || !sheet) return null;

  return (
    <section data-testid="activity">
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={show.isPending}
        onClick={() => {
          // the old lines go as soon as show is pressed again
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>
      {show.isError && <span data-testid="activity-error">The activity could not be read.</span>}
      {show.isSuccess && (
        <ol data-testid="activity-lines">
          {show.data.map((line) => (
            <li key={line} data-testid="activity-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 96, Component: Activity });
