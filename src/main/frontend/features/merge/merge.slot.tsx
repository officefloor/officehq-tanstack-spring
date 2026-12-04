import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { sheetKey } from '../sheet/sheetQuery';
import { mergePerson, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

// The "Merge" column of the people table: a pick of another person and the button that merges this
// one into them (a steward only). The merged person's claims, names, patrons and pool memberships
// move to the other and their row leaves the list, so every figure on the sheet is read again.
function MergeCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const people = usePeople(sheetId, user, true);
  const [into, setInto] = useState('');
  const [error, setError] = useRowError(person.id);

  const merge = useSingleMutation({
    mutationFn: (intoId: number) => mergePerson(sheetId, person.id, intoId, user),
    onSuccess: async () => {
      setInto('');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward can merge people.'
          : e instanceof HttpError && e.status === 409
            ? 'These people cannot be merged (the same person, or one of them retired).'
            : 'The person could not be merged.',
      ),
  });

  return (
    <td>
      <select
        data-testid="person-merge-into"
        aria-label="Merge into"
        value={into}
        onChange={(e) => {
          setInto(e.target.value);
          setError('');
        }}
      >
        <option value="">Choose…</option>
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
          setError('');
          if (into === '') {
            setError('Choose a person to merge into.');
            return;
          }
          merge.mutate(Number(into));
        }}
      >
        Merge
      </button>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 60, Component: () => <th>Merge</th> }),
  PersonColumnCells.fill({ order: 60, Component: MergeCell }),
];
