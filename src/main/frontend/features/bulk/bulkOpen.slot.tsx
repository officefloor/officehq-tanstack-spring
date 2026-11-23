import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { useClaimSelection } from './selection';

/** The checkbox that selects a claim for a bulk action. */
function ClaimSelect({ sheetId, claim }: { sheetId: string; user: string; claim: Claim }) {
  const { ids, set } = useClaimSelection(sheetId);
  return (
    <input
      type="checkbox"
      aria-label="Select claim"
      data-testid="claim-select"
      checked={ids.includes(claim.id)}
      onChange={(e) => set(claim.id, e.target.checked)}
    />
  );
}

type Result = { opened: number; refused: number };

/** Opens every selected claim that can be opened (numbered in list order), and shows how many were
 *  opened and how many refused. */
function BulkOpen({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = useClaimSelection(sheetId);
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const open = useMutation({
    mutationFn: (selected: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-open`, { user, ids: selected }),
    onSuccess: async (r) => {
      clear();
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      setResult(r);
    },
    onError: () => setError('The selected claims could not be opened.'),
  });
  return (
    <section data-testid="bulk-actions">
      <button
        type="button"
        data-testid="bulk-open"
        disabled={open.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          once(() => open.mutateAsync(ids));
        }}
      >
        Open selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Opened <span data-testid="bulk-opened">{result.opened}</span>, refused{' '}
          <span data-testid="bulk-refused">{result.refused}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-open-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contributions = [
  ClaimRow.fill({ order: 0, Component: ClaimSelect }),
  SheetMain.fill({ order: 15, Component: BulkOpen }),
];
