import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { peopleKey } from './people';
import type { Person } from './people';

// Approvers: on a person's row the user named as their approver, and a form that names one. The
// approver may approve or reject the person's PENDING claims as a steward may (never a claim they
// opened or last edited).

function ApproverHead() {
  return <th>Approver</th>;
}

function PersonApprover({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const save = useMutation({
    mutationFn: (approver: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/approver`, {
        user: approver.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const run = useRowAction(`person-${person.id}`, save);

  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>
      <input
        data-testid="person-approver-input"
        placeholder="user"
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          save.reset();
        }}
      />
      <button type="button" data-testid="person-approver-save" disabled={save.isPending} onClick={() => run(name)}>
        Set approver
      </button>
      {save.isError && <span data-testid="person-error">The approver could not be set (a user name is needed).</span>}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 36.5, Component: ApproverHead }),
  PersonColumns.fill({ order: 36.5, Component: PersonApprover }),
];
