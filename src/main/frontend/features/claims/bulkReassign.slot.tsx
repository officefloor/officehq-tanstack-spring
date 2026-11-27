import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import { useSelectedClaims } from './selection';

type Result = { reassigned: number; refused: number };

// Move the selected claims to another person together, each in list order (the order of people,
// newest claim first within a person) by exactly the rules of moving one claim; one that cannot be
// moved is left as it is. Shows how many were moved and how many refused; the counts are gone while
// the next press runs.
function BulkReassign() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const people = usePeople();
  const [to, setTo] = useState('');
  const move = useMutation({
    mutationFn: (v: { ids: number[]; personId: number }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-reassign`, { ...v, by: user }),
    onSuccess: async () => {
      selected.clear();
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(move);
  if (!user || !sheet) return null;
  const press = () => {
    const target = Number(to);
    submit({ ids: [...selected.ids], personId: to === '' || Number.isNaN(target) ? -1 : target });
  };
  return (
    <section data-testid="bulk-reassign-section">
      <select
        data-testid="bulk-reassign-to"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          move.reset();
        }}
      >
        <option value="">Move selected to…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <button type="button" data-testid="bulk-reassign" disabled={move.isPending} onClick={press}>
        Reassign selected ({selected.ids.size})
      </button>
      {move.isSuccess && (
        <span>
          {' '}Reassigned <strong data-testid="bulk-reassigned">{move.data.reassigned}</strong>, refused{' '}
          <strong data-testid="bulk-reassign-refused">{move.data.refused}</strong>
        </span>
      )}
      {move.isError && <span data-testid="bulk-reassign-error"> The selected claims could not be reassigned.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 17, Component: BulkReassign });
