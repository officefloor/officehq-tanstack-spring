import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { DATE } from '../claims/claims';
import { usePeople, useRetirePerson } from './people';

/** A person's retirement: whether they are retired and from when, and the date and button that retire them. */
function PersonRetire({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const retire = useRetirePerson(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    retire.reset();
  };
  const acted = useRowAction(personId, changed);
  return (
    <td>
      Retired <span data-testid="person-retired">{person?.retired ? 'yes' : 'no'}</span>{' '}
      from <span data-testid="person-retired-from">{person?.retiredFrom ?? ''}</span>{' '}
      <input
        data-testid="person-retire-date"
        placeholder="YYYY-MM-DD (today)"
        size={12}
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() => {
          acted();
          const d = date.trim();
          if (!DATE.test(d)) {
            setInvalid(true);
            return;
          }
          retire.mutate(d, { onSuccess: () => setDate('') });
        }}
      >
        Retire
      </button>
      {(invalid || retire.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A retirement date is YYYY-MM-DD.' : 'Could not retire the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 30, Component: PersonRetire });
