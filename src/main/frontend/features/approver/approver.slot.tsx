import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople, useSetApprover } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';

function ApproverHead() {
  return <th>Approver</th>;
}

/**
 * The person's approver (blank: none), the user who may approve or reject their PENDING claims as a
 * steward may, and the control that names one. A refused change shows the person's
 * error, which the next press or a change of the entry clears.
 */
function PersonApprover({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const set = useSetApprover(sheetId, personId);
  const setOnce = useSubmitOnce(set);
  const touchRow = usePersonRowAction(sheetId, personId, set.reset);
  const [user, setUser] = useState('');
  return (
    <td data-testid="person-approving">
      <span data-testid="person-approver">{person?.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        placeholder="user"
        value={user}
        onChange={(e) => {
          setUser(e.target.value);
          set.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={set.isPending || person === undefined}
        onClick={() => {
          touchRow();
          setOnce(user.trim(), { onSuccess: () => setUser('') });
        }}
      >
        Set approver
      </button>
      {set.isError && (
        <p role="alert" data-testid="person-error">
          {set.error instanceof HttpError && set.error.status === 403
            ? "Your role may not set a person's approver."
            : set.error instanceof HttpError && set.error.status === 400
              ? 'Give a user name without spaces.'
              : 'The approver could not be set.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 47, Component: ApproverHead }),
  PersonRow.fill({ order: 47, Component: PersonApprover }),
];
