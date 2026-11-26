import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { usePeople, type PersonView } from './usePeople';

function MergeHead() {
  return <th>Merge</th>;
}

// A picker of the person to merge this one into, and the button that merges. Only a steward may
// merge; the server refuses anyone else, the person themselves, and a retired person on either
// side. A merge moves claims, aliases, patrons and pool memberships to the other person and the
// merged person leaves the list, so every query of the sheet is re-read.
function PersonMerge({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const people = usePeople(sheetId);
  const [intoId, setIntoId] = useState('');
  const queryClient = useQueryClient();

  const merge = useSingleFlightMutation({
    mutationFn: (id: number | null) =>
      id === null
        ? Promise.reject(new Error('no person chosen'))
        : postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge`, {
            intoId: id,
            user,
          }),
    onSuccess: async () => {
      setIntoId('');
      await queryClient.invalidateQueries();
    },
  });

  const announce = usePersonRowAction(person.id, merge.reset);

  return (
    <td>
      <select
        data-testid="person-merge-into"
        aria-label="Merge into"
        value={intoId}
        onChange={(e) => {
          setIntoId(e.target.value);
          merge.reset();
        }}
      >
        <option value="">Merge into…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button
        type="button"
        data-testid="person-merge"
        disabled={merge.isPending}
        onClick={() => {
          announce();
          merge.reset();
          merge.mutate(intoId === '' ? null : Number(intoId));
        }}
      >
        Merge
      </button>
      {merge.isError && (
        <p role="alert" data-testid="person-error">
          The person could not be merged.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 58, Component: MergeHead }),
  PersonCells.fill({ order: 58, Component: PersonMerge }),
];
