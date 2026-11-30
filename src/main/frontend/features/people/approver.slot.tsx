import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { usePeople, useSetApprover } from './people';

/** The person's approver: the user named, and the entry and button that name one (blank names none).
 *  That user may approve or reject the person's PENDING claims as a steward may. */
function PersonApprover({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const setApprover = useSetApprover(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [name, setName] = useState('');
  const changed = () => setApprover.reset();
  const acted = useRowAction(personId, changed);
  return (
    <td>
      Approver <span data-testid="person-approver">{person?.approver ?? ''}</span>{' '}
      <input
        data-testid="person-approver-input"
        placeholder="User"
        size={10}
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-approver-save"
        disabled={setApprover.isPending || !person}
        onClick={() => {
          acted();
          setApprover.mutate(name.trim(), { onSuccess: () => setName('') });
        }}
      >
        Set approver
      </button>
      {setApprover.isError && <p data-testid="person-error">Could not set the approver.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 43.5, Component: PersonApprover });
