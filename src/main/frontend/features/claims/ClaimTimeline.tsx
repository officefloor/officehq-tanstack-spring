import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

// A claim's timeline: the audit lines about it, newest first, as the file holds them — the lines
// carrying its number, or (for a claim with no number) those naming its person, amount and date.
// Each press of the button reads the file afresh; nothing is kept here.
export function ClaimTimeline({ sheetId, claimId }: { sheetId: string; claimId: number }) {
  const [press, setPress] = useState(0);
  const lines = useQuery({
    queryKey: ['sheet', sheetId, 'claim-timeline', claimId, press] as const,
    queryFn: () =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/audit/claims/${claimId}`),
    enabled: press > 0,
    gcTime: 0,
  });
  return (
    <>
      <button
        type="button"
        data-testid="claim-timeline"
        disabled={lines.isFetching}
        onClick={() => setPress((p) => p + 1)}
      >
        Timeline
      </button>
      {lines.isError && (
        <span role="alert" data-testid="claim-timeline-error">
          {' '}The timeline could not be read.
        </span>
      )}
      {press > 0 && (
        <ol data-testid="claim-timeline-list">
          {(lines.data ?? []).map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </>
  );
}
