import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { usePeople, type Person } from './people';

function MergeHead() {
  return <th>Merge</th>;
}

// A steward merges the person into another on the sheet: the other takes over their claims, names, patrons and pool
// memberships, and the person leaves the list. Anyone else, the same person, or either of them retired, is refused
// with the row's error.
function PersonMerge({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [into, setInto] = useState('');
  const once = useSubmitOnce();
  const merge = useMutation({
    mutationFn: (intoId: number) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/merge`, { intoId }),
    onSuccess: async () => {
      setInto('');
      // a merge moves claims, names, patrons and pool memberships and drops statements: re-read the whole sheet
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, merge.reset);
  // The steward who made the last merge into this person undoes it, on the same sheet-today: the merged person is back
  // at the end of the list with the claims that came from them and their own aliases. Anyone else, any later day, or a
  // person with no merge to undo is refused with the row's error.
  const undo = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/merge-undo`, {}),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const undoActionTaken = usePersonRowAction(sheet, personId, undo.reset);

  return (
    <td>
      <select
        data-testid="person-merge-into"
        value={into}
        onChange={(e) => {
          setInto(e.target.value);
          merge.reset();
          undo.reset();
        }}
      >
        <option value="">Merge into…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending}
        onClick={() =>
          once(() => {
            merge.reset();
            undo.reset();
            rowActionTaken();
            return merge.mutateAsync(Number(into));
          })
        }
      >
        Merge
      </button>
      <button
        type="button"
        data-testid="person-merge-undo"
        disabled={undo.isPending}
        onClick={() =>
          once(() => {
            merge.reset();
            undo.reset();
            undoActionTaken();
            return undo.mutateAsync();
          })
        }
      >
        Undo merge
      </button>
      {undo.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only the steward who made the last merge into this person may undo it, on the same day it was made.
        </span>
      )}
      {merge.isError && (
        <span data-testid="person-error" role="alert">
          {' '}Only a steward may merge a person, into another person on the sheet, neither of them retired.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 39, Component: MergeHead }),
  PersonCells.fill({ order: 39, Component: PersonMerge }),
];
