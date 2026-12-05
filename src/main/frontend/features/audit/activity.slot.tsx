import { useState } from 'react';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { fetchActivity } from './auditQuery';

// The sheet's activity: how many of each event every user has in the sheet's audit file, read
// each time the button is pressed, one line "<user> <EVENT> <count>", sorted by user then event.
function Activity() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [shown, setShown] = useState<{ sheetId: string; lines: string[] } | null>(null);
  const [error, setError] = useState('');

  const show = useSingleMutation({
    mutationFn: () => fetchActivity(sheetId, user),
    onSuccess: (lines) => setShown({ sheetId, lines }),
    onError: () => setError('The activity could not be read.'),
  });

  if (!user || !sheet.data) return null;

  const lines = shown && shown.sheetId === sheetId ? shown.lines : [];

  return (
    <section data-testid="activity">
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={show.isPending}
        onClick={() => {
          setError('');
          setShown(null);
          show.mutate();
        }}
      >
        Show activity
      </button>
      {error && (
        <span data-testid="activity-error" role="alert">
          {error}
        </span>
      )}
      <ol>
        {lines.map((line, i) => (
          <li key={i} data-testid="activity-line">
            <code>{line}</code>
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 96, Component: Activity });
