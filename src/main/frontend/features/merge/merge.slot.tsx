import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function MergeHead() {
  return <th>Merge</th>;
}

/** The control that merges the person into another person on the sheet (a steward only): the
 *  person leaves the list and the other takes over their claims, names, patrons and pools. */
function PersonMerge({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const people = usePeople(sheetId).data ?? [];
  const [chosen, setChosen] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const merge = useMutation({
    mutationFn: (intoId: number) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/merge`, {
        user,
        intoId,
      }),
    onSuccess: async () => {
      setChosen('');
      // A merge moves claims, names, patrons and pool shares: everything on the sheet is re-read.
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That person could not be merged.'),
  });

  return (
    <td>
      <select
        data-testid="person-merge-into"
        value={chosen}
        onChange={(e) => {
          setError('');
          setChosen(e.target.value);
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
        disabled={merge.isPending}
        onClick={() => {
          act();
          if (chosen === '') {
            setError('Choose a person to merge into first.');
            return;
          }
          once(() => merge.mutateAsync(Number(chosen)));
        }}
      >
        Merge
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 95, Component: MergeHead }),
  PersonRow.fill({ order: 95, Component: PersonMerge }),
];
