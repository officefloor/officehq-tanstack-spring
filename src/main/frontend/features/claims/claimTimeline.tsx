import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// A claim's timeline: on demand, the audit lines about the claim, newest first, each as the audit
// file holds it — those carrying its number, or for a claim with no number those naming its
// person, amount and date together. Each press re-reads the file.
export function ClaimTimeline({ claimId }: { claimId: number }) {
  const [sheet] = useCurrentSheet();
  const show = useMutation({
    mutationFn: () =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/claims/${claimId}/timeline`),
  });
  return (
    <>
      <button
        type="button"
        data-testid="claim-timeline"
        disabled={show.isPending}
        onClick={() => {
          // the old list goes as soon as the button is pressed again
          show.reset();
          show.mutate();
        }}
      >
        Timeline
      </button>
      {show.isError && <span data-testid="claim-timeline-error">The timeline could not be read.</span>}
      {show.isSuccess && (
        <ol data-testid="claim-timeline-lines">
          {show.data.map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </>
  );
}
