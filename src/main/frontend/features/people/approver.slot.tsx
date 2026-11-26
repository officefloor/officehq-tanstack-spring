import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey } from './usePeople';
import { useRowAction } from './useRowAction';
import type { Person } from './usePeople';

/**
 * A person's approver: the user who may approve or reject their PENDING claims as a steward may
 * (not one they opened or last edited), and the entry and button an editor sets it with (blank:
 * none). A refusal shows the person's error, which goes as soon as the entry is changed or the next
 * action on the row is taken.
 */
function PersonApprover({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [approver, setApprover] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { approver: string; user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/approver`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setApprover('');
    },
  });
  const taken = useRowAction(person.id, save.reset);

  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        aria-label="Approver"
        value={approver}
        onChange={(e) => {
          setApprover(e.target.value);
          save.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={save.isPending}
        onClick={() => {
          taken();
          submit({ approver, user });
        }}
      >
        Set approver
      </button>
      {save.isError && <span role="alert" data-testid="person-error"> The approver could not be set.</span>}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 43, Component: () => <th>Approver</th> }),
  PersonCells.fill({ order: 43, Component: PersonApprover }),
];
