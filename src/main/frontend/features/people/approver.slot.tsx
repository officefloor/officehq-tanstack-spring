import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';

function ApproverHead() {
  return <th>Approver</th>;
}

// The person's approver: a user who may approve or reject the person's PENDING claims as a steward
// may (still not one they opened or last edited). A blank name clears it.
function PersonApprover({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const [approver, setApprover] = useState('');
  const queryClient = useQueryClient();

  const save = useSingleFlightMutation({
    mutationFn: (name: string) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/approver`, {
        approver: name,
        user,
      }),
    onSuccess: async () => {
      setApprover('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, save.reset);

  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        aria-label="Approver"
        placeholder="User"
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
          announce();
          save.reset();
          save.mutate(approver.trim());
        }}
      >
        Set approver
      </button>
      {save.isError && (
        <p role="alert" data-testid="person-error">
          The approver could not be set.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 47, Component: ApproverHead }),
  PersonCells.fill({ order: 47, Component: PersonApprover }),
];
