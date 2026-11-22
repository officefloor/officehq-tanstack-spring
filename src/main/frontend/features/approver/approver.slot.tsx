import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';

/**
 * A person's approver: the user name who may approve or reject the person's PENDING claims as a
 * steward may (though not one they opened or last edited), and the control that sets it (blank: none).
 */
function ApproverCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const [approver, setApprover] = useState('');
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { approver: string }) =>
      postJson<Person>(`${peoplePath(sheet)}/${person.id}/approver`, { user, ...body }),
    onSuccess: async () => {
      setApprover('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
    onError: () => setError("This person's approver could not be set."),
  });

  const press = () => {
    setError('');
    if (!once.take()) return;
    save.mutate({ approver: approver.trim() });
  };

  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        placeholder="user"
        value={approver}
        onChange={(e) => {
          setApprover(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="button" data-testid="person-approver-save" disabled={save.isPending} onClick={press}>
        Set approver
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
  PersonColumns.fill({ order: 37, Component: () => <th>Approver</th> }),
  PersonCells.fill({ order: 37, Component: ApproverCell }),
];
