import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey } from '../claims/claims';
import { peopleKey, usePeople } from '../people/people';
import { useClaimSelection } from './selection';

type Result = { reassigned: number; refused: number };

/** Moves every selected claim that can be moved to the chosen person (in list order, each as its
 *  Reassign button would), and shows how many were moved and how many refused. */
function BulkReassign({ sheetId, user }: { sheetId: string; user: string }) {
  const { ids, clear } = useClaimSelection(sheetId);
  const people = usePeople(sheetId);
  const [to, setTo] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const reassign = useMutation({
    mutationFn: (v: { selected: number[]; personId: number }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/bulk-reassign`, {
        user,
        ids: v.selected,
        personId: v.personId,
      }),
    onSuccess: async (r) => {
      clear();
      await queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setResult(r);
    },
    onError: () => setError('The selected claims could not be moved.'),
  });
  return (
    <section data-testid="bulk-reassign-actions">
      <select
        aria-label="Move selected to"
        data-testid="bulk-reassign-to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          setError('');
        }}
      >
        <option value="">Move to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="bulk-reassign"
        disabled={reassign.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          if (to === '') {
            setError('Choose the person to move the selected claims to.');
            return;
          }
          once(() => reassign.mutateAsync({ selected: ids, personId: Number(to) }));
        }}
      >
        Move selected ({ids.length})
      </button>
      {result && (
        <span>
          {' '}Moved <span data-testid="bulk-reassigned">{result.reassigned}</span>, refused{' '}
          <span data-testid="bulk-reassign-refused">{result.refused}</span>
        </span>
      )}
      {error && (
        <span role="alert" data-testid="bulk-reassign-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 17, Component: BulkReassign });
