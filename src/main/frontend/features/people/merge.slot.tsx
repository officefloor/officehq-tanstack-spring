import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { usePeople } from './usePeople';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * The select of another person and the button that merge this person into them (a steward only).
 * The merged person's claims, names, patrons and pool memberships go to the other and the merged
 * person leaves the list, so the whole sheet is read again. A refused merge (not a steward, the
 * same person, or either retired) shows the person's error, which goes as soon as the choice is
 * changed or the next action on the row is taken.
 */
function PersonMerge({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const people = usePeople(sheetId).data ?? [];
  const [chosen, setChosen] = useState('');
  const queryClient = useQueryClient();
  const [merge, submit] = useSubmitOnce({
    mutationFn: (body: { intoId: number; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge`, body),
    onSuccess: async () => {
      setChosen('');
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const taken = useRowAction(person.id, merge.reset);

  return (
    <td>
      <select
        data-testid="person-merge-into"
        aria-label="Merge into"
        value={chosen}
        onChange={(e) => {
          setChosen(e.target.value);
          merge.reset();
        }}
      >
        <option value="">Merge into…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending || chosen === ''}
        onClick={() => {
          taken();
          submit({ intoId: Number(chosen), user });
        }}
      >
        Merge
      </button>
      {merge.isError && <span role="alert" data-testid="person-error"> The person could not be merged.</span>}
    </td>
  );
}

/**
 * The button that undoes the last merge into this person (the steward who made it, on the sheet's
 * today it was made): the merged person is back at the end of the list with the claims that came
 * from them, so the whole sheet is read again. A refused undo (anyone else, a later day, or no merge
 * to undo) shows the person's error, which goes with the next action on the row.
 */
function PersonMergeUndo({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const queryClient = useQueryClient();
  const [undo, submit] = useSubmitOnce({
    mutationFn: (body: { user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge-undo`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
  const taken = useRowAction(person.id, undo.reset);

  return (
    <td>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() => {
          taken();
          submit({ user });
        }}
      >
        Undo merge
      </button>
      {undo.isError && <span role="alert" data-testid="person-error"> The merge could not be undone.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 70, Component: () => <th>Merge</th> }),
  PersonCells.fill({ order: 70, Component: PersonMerge }),
  PersonColumns.fill({ order: 71, Component: () => <th>Undo merge</th> }),
  PersonCells.fill({ order: 71, Component: PersonMergeUndo }),
];
