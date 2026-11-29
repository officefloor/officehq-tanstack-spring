import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { liveKey } from '../../api/liveReads';
import { peopleKey, usePeople, type Person } from './people';

function ApproverHead() {
  return <th>Approver</th>;
}

// The person's approver: a user name who may approve or reject the person's PENDING claims as a steward may (not
// the claims they opened or last edited themselves), and the form that names them (blank: none).
function PersonApprover({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const [user, setUser] = useState('');
  const once = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { user: string }) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/approver`, body),
    onSuccess: async () => {
      setUser('');
      await qc.invalidateQueries({ queryKey: liveKey(peopleKey(sheet), true) });
      await qc.invalidateQueries({ queryKey: peopleKey(sheet), exact: true });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, save.reset);

  return (
    <td>
      <span data-testid="person-approver">{person?.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        placeholder="user name"
        value={user}
        onChange={(e) => {
          setUser(e.target.value);
          save.reset();
        }}
      />
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={save.isPending}
        onClick={() =>
          once(() => {
            save.reset();
            rowActionTaken();
            return save.mutateAsync({ user: user.trim() });
          })
        }
      >
        Set approver
      </button>
      {save.isError && (
        <span data-testid="person-error" role="alert">
          {' '}An approver is a single user name, and your role must be allowed to change the sheet.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 36.5, Component: ApproverHead }),
  PersonCells.fill({ order: 36.5, Component: PersonApprover }),
];
