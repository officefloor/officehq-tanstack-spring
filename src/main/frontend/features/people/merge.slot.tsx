import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from './people';
import type { Person } from './people';

// Merge: a steward merges a person into another chosen on the row. The merged person's claims,
// names, patrons and pool memberships go to the other and they leave the list; anyone else, the
// person themselves, or either of them retired, is refused with the row's error.

function MergeHead() {
  return <th>Merge</th>;
}

function PersonMerge({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const queryClient = useQueryClient();
  const [into, setInto] = useState('');
  const merge = useMutation({
    mutationFn: (intoId: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/merge`, {
        intoId: intoId === '' ? null : Number(intoId),
        by: user,
      }),
    onSuccess: async () => {
      setInto('');
      // the claims, statements, pools, patrons and every total move with the merge
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const run = useRowAction(`person-${person.id}`, merge);

  return (
    <td>
      <select
        data-testid="person-merge-into"
        value={into}
        onChange={(e) => {
          setInto(e.target.value);
          merge.reset();
        }}
      >
        <option value="">Merge into…</option>
        {(people.data ?? []).map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>
      <button type="button" data-testid="person-merge" disabled={merge.isPending} onClick={() => run(into)}>
        Merge
      </button>
      {merge.isError && (
        <span data-testid="person-error">
          The person could not be merged (only a steward merges, into someone else, neither retired).
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 55, Component: MergeHead }),
  PersonColumns.fill({ order: 55, Component: PersonMerge }),
];
