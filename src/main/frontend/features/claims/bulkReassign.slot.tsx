import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { usePeople } from '../people/people';
import { clearSelection, useSelection } from './bulkOpen.slot';

type Result = { reassigned: number; refused: number };

// Moves every selected claim to the chosen person by the rules of moving one, in list order (people in
// list order, a person's claims newest first), as the signed-in user; each that cannot be moved is
// left as it is. Shows how many were moved and how many refused; the counts are cleared while a new
// press runs.
function BulkReassign({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = useSelection(sheet);
  const people = usePeople(sheet);
  const [to, setTo] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (v: { ids: number[]; personId: number | null }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-reassign`, v),
    onSuccess: async () => {
      clearSelection(sheet);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <select
        data-testid="bulk-reassign-to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          if (!run.isPending) run.reset();
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>{p.name}</option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], personId: to ? Number(to) : null });
          })
        }
      >
        Move selected claims ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Moved: <strong data-testid="bulk-reassigned">{run.data.reassigned}</strong>
          {' '}Refused: <strong data-testid="bulk-reassign-refused">{run.data.refused}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="bulk-reassign-error" role="alert">
          {' '}The selected claims could not be moved; choose a person and try again.
        </span>
      )}
    </p>
  );
}

export const contribution = HomePage.fill({ order: 17.2, Component: BulkReassign });
