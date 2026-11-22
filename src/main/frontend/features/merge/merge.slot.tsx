import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peoplePath, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';
import { sheetKey } from '../session/session';

/**
 * Merging a person into another: a select of the other person and the button that merges. The
 * merged person's claims, aliases, patrons and pool memberships go to the other and they leave the
 * list, so every figure on the sheet is re-read once it is done. Only a steward may merge. The
 * steward who made the last merge into this person may undo it the same sheet-today: the merged
 * person is back at the end of the list with the claims and aliases that came from them.
 */
function MergeCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const { data: people = [] } = usePeople(sheet);
  const [into, setInto] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const merge = useMutation({
    onSettled: once.release,
    mutationFn: (target: number) => postJson<void>(`${peoplePath(sheet)}/${person.id}/merge`, { user, into: target }),
    onSuccess: async () => {
      setInto('');
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () => setError('This person could not be merged.'),
  });

  const undo = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<void>(`${peoplePath(sheet)}/${person.id}/merge/undo`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () => setError('The last merge into this person could not be undone.'),
  });

  const pressUndo = () => {
    setError('');
    if (!once.take()) return;
    undo.mutate();
  };

  const press = () => {
    setError('');
    if (into === '') {
      setError('Choose a person to merge into.');
      return;
    }
    if (!once.take()) return;
    merge.mutate(Number(into));
  };

  return (
    <td>
      <select
        data-testid="person-merge-into"
        value={into}
        onChange={(e) => {
          setInto(e.target.value);
          setError('');
        }}
      >
        <option value="">Merge into…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <button type="button" data-testid="person-merge" disabled={merge.isPending} onClick={press}>
        Merge
      </button>{' '}
      <button type="button" data-testid="person-merge-undo" disabled={undo.isPending} onClick={pressUndo}>
        Undo merge
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 95, Component: () => <th>Merge</th> }),
  PersonCells.fill({ order: 95, Component: MergeCell }),
];
