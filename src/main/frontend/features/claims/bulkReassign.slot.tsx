import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { claimsKey } from './useClaims';
import { clearClaimSelection, useClaimSelection } from './useClaimSelection';

type Result = { reassigned: number; refused: number };

/**
 * Moves every ticked claim to the chosen person at once, each in list order (people in list order,
 * newest claim first within a person) by the rules of moving one claim; one that cannot be moved is
 * left as it is. Shows how many were moved and how many refused; the counts go while the next press
 * runs.
 */
function BulkReassign({ sheetId, user }: { sheetId: string; user: string }) {
  const selection = useClaimSelection(sheetId);
  const people = usePeople(sheetId).data ?? [];
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [move, submit] = useSubmitOnce({
    mutationFn: (body: { ids: number[]; personId: number; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/reassign`, body),
    onSuccess: async () => {
      clearClaimSelection(sheetId);
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
    },
  });
  const press = () => {
    const target = people.find((p) => String(p.id) === to) ?? people[0];
    if (target !== undefined) submit({ ids: [...selection], personId: target.id, user });
  };

  return (
    <p>
      <select
        data-testid="bulk-reassign-to"
        aria-label="Move selected claims to"
        value={to}
        onChange={(e) => { move.reset(); setTo(e.target.value); }}
      >
        {people.map((p) => <option key={p.id} value={String(p.id)}>{p.name}</option>)}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={move.isPending || people.length === 0}
        onClick={press}
      >
        Move selected claims
      </button>
      {move.isSuccess && (
        <>
          {' '}Moved: <strong data-testid="bulk-reassigned">{move.data.reassigned}</strong>{' '}
          Refused: <strong data-testid="bulk-reassign-refused">{move.data.refused}</strong>
        </>
      )}
      {move.isError && <span role="alert" data-testid="bulk-reassign-error"> The claims could not be moved.</span>}
    </p>
  );
}

export const contribution = SheetBody.fill({ order: 22.5, Component: BulkReassign });
