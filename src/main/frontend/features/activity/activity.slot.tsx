import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { SheetMain } from '../../slots/defs/sheetMain';
import { fetchActivity } from './activity';

/** The sheet's activity: per user and event, how many audit lines the sheet holds. It writes nothing. */
function ActivityPanel({ sheetId }: { sheetId: string; user: string }) {
  const [lines, setLines] = useState<string[]>([]);
  const show = useMutation({
    mutationFn: () => fetchActivity(sheetId),
    onMutate: () => setLines([]),
    onSuccess: (data) => setLines(data),
  });
  return (
    <section data-testid="activity-panel">
      <h2>Activity</h2>
      <button type="button" data-testid="activity-show" disabled={show.isPending} onClick={() => show.mutate()}>
        Show
      </button>
      {show.isError && (
        <span role="alert" data-testid="activity-error">
          The activity could not be read.
        </span>
      )}
      <ul>
        {lines.map((line) => (
          <li key={line} data-testid="activity-line">
            {line}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 91, Component: ActivityPanel });
