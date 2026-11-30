import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useFlagPerson, usePeople } from './people';

const DAY = /^\d{4}-\d{2}-\d{2}$/;

/** A steward's flag on the person: the reason while it is in force, and the reason, until-date and
 *  button that set one. */
function PersonFlag({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const flag = useFlagPerson(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    flag.reset();
  };
  const acted = useRowAction(personId, changed);
  return (
    <td>
      Flag <span data-testid="person-flag-shown">{person?.flag ?? ''}</span>{' '}
      <input
        data-testid="person-flag-reason"
        placeholder="Reason"
        size={12}
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="person-flag-until"
        placeholder="Until YYYY-MM-DD"
        size={12}
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending || !person}
        onClick={() => {
          acted();
          const r = reason.trim();
          const u = until.trim();
          if (r === '' || !DAY.test(u)) {
            setInvalid(true);
            return;
          }
          flag.mutate({ reason: r, until: u }, {
            onSuccess: () => {
              setReason('');
              setUntil('');
            },
          });
        }}
      >
        Flag
      </button>
      {(invalid || flag.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A flag needs a reason and an until date YYYY-MM-DD.' : 'Could not flag the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 43, Component: PersonFlag });
