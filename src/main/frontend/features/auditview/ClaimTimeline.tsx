import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

const timelinePath = (sheetId: string, claimId: number) =>
  `/api/sheets/${encodeURIComponent(sheetId)}/audit/claims/${claimId}`;

/**
 * A claim's timeline: the button that lists the audit lines about the claim, newest first, each as
 * the file holds it. Each press re-reads the file; the old list is gone while it is read.
 */
export function ClaimTimeline({ sheetId, claimId }: { sheetId: string; claimId: number }) {
  const show = useMutation({ mutationFn: () => getJson<string[]>(timelinePath(sheetId, claimId)) });
  return (
    <>
      <button
        type="button"
        data-testid="claim-timeline"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Timeline
      </button>
      {show.isError && (
        <p role="alert" data-testid="claim-timeline-error">
          The timeline could not be read.
        </p>
      )}
      <ol data-testid="claim-timeline-list">
        {(show.data ?? []).map((line, i) => (
          <li key={i} data-testid="claim-timeline-line">
            {line}
          </li>
        ))}
      </ol>
    </>
  );
}
