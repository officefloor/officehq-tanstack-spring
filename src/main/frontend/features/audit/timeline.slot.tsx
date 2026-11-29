import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { ClaimCells } from '../../slots/defs/claimRow';

// A claim's timeline: the audit lines about it exactly as the file holds them, newest first, read each time the
// button is pressed — for a numbered claim the lines carrying its number, otherwise the lines naming its person,
// amount and date together. It reads the file; it records nothing.
function ClaimTimeline({ sheet, claimId }: { sheet: string; claimId: number; date: string; dueBy: string }) {
  const show = useMutation({
    mutationFn: () =>
      getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/audit/claims/${claimId}`),
  });

  return (
    <span>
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
        <span data-testid="claim-timeline-error" role="alert">
          {' '}The timeline could not be read.
        </span>
      )}
      {show.isSuccess && (
        <ol data-testid="claim-timeline-lines">
          {show.data.map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">
              <code>{line}</code>
            </li>
          ))}
        </ol>
      )}
    </span>
  );
}

export const contribution = ClaimCells.fill({ order: 30, Component: ClaimTimeline });
