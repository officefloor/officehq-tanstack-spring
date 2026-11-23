import { useState } from 'react';
import { useMutation } from '@tanstack/react-query';
import { ClaimRow } from '../../slots/defs/claimRow';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { fetchClaimTimeline } from './timeline';

/** A button on the claim that lists its timeline: the audit lines about it, newest first. Each
 *  press re-reads the audit file. It writes nothing. */
function ClaimTimeline({ sheetId, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const [lines, setLines] = useState<string[] | null>(null);
  const show = useMutation({
    mutationFn: () => fetchClaimTimeline(sheetId, claim.id),
    onMutate: () => setLines(null),
    onSuccess: (data) => setLines(data),
  });
  return (
    <span>
      <button type="button" data-testid="claim-timeline" disabled={show.isPending} onClick={() => show.mutate()}>
        Timeline
      </button>
      {show.isError && (
        <span role="alert" data-testid="claim-timeline-error">
          The timeline could not be read.
        </span>
      )}
      {lines !== null && (
        <ol data-testid="claim-timeline-lines">
          {lines.map((line, i) => (
            <li key={i} data-testid="claim-timeline-line">
              {line}
            </li>
          ))}
        </ol>
      )}
    </span>
  );
}

export const contribution = ClaimRow.fill({ order: 95, Component: ClaimTimeline });
