import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function ApproverHead() {
  return <th>Approver</th>;
}

/** The person's approver — a user who may approve or reject the person's PENDING claims as a
 *  steward may (not a claim they opened or last edited) — and the control that sets it (blank:
 *  none). */
function PersonApprover({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const [approver, setApprover] = useState('');
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const save = useMutation({
    mutationFn: (name: string) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/approver`, {
        user,
        approver: name,
      }),
    onSuccess: async () => {
      setApprover('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: () => setError('The approver could not be set: a viewer may not set one.'),
  });
  return (
    <td>
      <span data-testid="person-approver">{person.approver ?? ''}</span>{' '}
      <input
        aria-label="Approver"
        data-testid="person-approver-input"
        value={approver}
        onChange={(e) => {
          setApprover(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={save.isPending}
        onClick={() => {
          act();
          const name = approver.trim();
          if (/\s/.test(name)) {
            setError('Enter a single user name.');
            return;
          }
          once(() => save.mutateAsync(name));
        }}
      >
        Set approver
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
  PeopleHead.fill({ order: 58, Component: ApproverHead }),
  PersonRow.fill({ order: 58, Component: PersonApprover }),
];
