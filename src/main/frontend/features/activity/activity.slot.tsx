import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';

// The sheet's activity: for every user and every event in the sheet's audit lines, one line
// "<user> <EVENT> <count>", sorted by user then event. Each press of Show reads the file afresh.
function Activity({ sheetId }: { sheetId: string; user: string }) {
  const [press, setPress] = useState(0);

  const lines = useQuery({
    queryKey: ['sheet', sheetId, 'activity', press] as const,
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit/activity`),
    enabled: press > 0,
    gcTime: 0,
  });

  return (
    <section data-testid="activity-panel">
      <h2>Activity</h2>
      <button type="button" data-testid="activity-show" disabled={lines.isFetching} onClick={() => setPress((p) => p + 1)}>
        Show
      </button>
      {lines.isError && (
        <span role="alert" data-testid="activity-error">
          {' '}The activity could not be read.
        </span>
      )}
      <ol data-testid="activity-list">
        {(lines.data ?? []).map((line) => (
          <li key={line} data-testid="activity-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 98, Component: Activity });
