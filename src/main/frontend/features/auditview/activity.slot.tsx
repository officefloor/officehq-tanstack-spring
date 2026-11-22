import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

const activityPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/activity`;

/**
 * The sheet's activity: for every user and event in the sheet's audit lines, one line
 * "<user> <EVENT> <count>", sorted by user then event. Read from the audit file on each "Show".
 */
function Activity({ sheet }: { user: string; sheet: string }) {
  const [lines, setLines] = useState<string[]>([]);
  const [error, setError] = useState('');

  const show = useMutation({
    mutationFn: () => getJson<string[]>(activityPath(sheet)),
    onSuccess: (read) => setLines(read),
    onError: () => setError('The activity could not be read.'),
  });

  return (
    <section data-testid="activity-panel">
      <h2>Activity</h2>
      <button
        type="button"
        data-testid="activity-show"
        disabled={show.isPending}
        onClick={() => {
          setError('');
          setLines([]);
          show.mutate();
        }}
      >
        Show
      </button>
      {error && (
        <p role="alert" data-testid="activity-error">
          {error}
        </p>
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

export const contribution = SheetPanels.fill({ order: 91, Component: Activity });
