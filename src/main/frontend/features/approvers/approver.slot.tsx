import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { peopleKey, setApprover } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

// The "Approver" column of the people table: the user who may approve or reject the person's
// PENDING claims as a steward may (though not a claim they opened or last edited), and an entry
// with the button that sets it (blank: none).
function ApproverCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [approver, setApproverText] = useState('');
  const [error, setError] = useRowError(person.id);

  const save = useSingleMutation({
    mutationFn: (a: string) => setApprover(sheetId, person.id, a, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setApproverText('');
    },
    onError: () => setError('The approver could not be set.'),
  });

  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        aria-label="Approver"
        placeholder="approver"
        value={approver}
        onChange={(e) => {
          setApproverText(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={save.isPending}
        onClick={() => {
          setError('');
          save.mutate(approver);
        }}
      >
        Set approver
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
  PersonColumnHeads.fill({ order: 5.7, Component: () => <th>Approver</th> }),
  PersonColumnCells.fill({ order: 5.7, Component: ApproverCell }),
];
