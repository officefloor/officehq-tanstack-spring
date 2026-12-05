import { useState } from 'react';
import { useSingleMutation } from '../../query/useSingleMutation';
import { fetchClaimTimeline } from './auditQuery';

// A claim's timeline: a button that reads the audit lines about the claim from the audit file
// (newest first) each time it is pressed, and the list of those lines. The old list is gone while
// the new one is read.
export function ClaimTimeline({ sheetId, user, claimId }: { sheetId: string; user: string; claimId: number }) {
  const [lines, setLines] = useState<string[] | null>(null);
  const [error, setError] = useState('');
  const show = useSingleMutation({
    mutationFn: () => fetchClaimTimeline(sheetId, claimId, user),
    onSuccess: (read) => setLines(read),
    onError: () => setError('The timeline could not be read.'),
  });
  return (
    <>
      <button
        type="button"
        data-testid="claim-timeline"
        disabled={show.isPending}
        onClick={() => {
          setLines(null);
          setError('');
          show.mutate();
        }}
      >
        Timeline
      </button>
      {error && (
        <span data-testid="claim-timeline-error" role="alert">
          {error}
        </span>
      )}
      {lines && (
        <ol data-testid="claim-timeline-lines">
          {lines.map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">
              <code>{line}</code>
            </li>
          ))}
        </ol>
      )}
    </>
  );
}
