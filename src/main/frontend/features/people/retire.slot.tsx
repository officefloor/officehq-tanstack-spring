import { useState } from 'react';
import { useColumnShown } from './columns';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { DATE } from '../claims/claims';
import { usePeople, useRetirePerson, useUnretirePerson } from './people';
import { Fig } from '../locale/Fig';

/** A person's retirement: whether they are retired and from when, and the date and button that retire them. */
function PersonRetire({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const retire = useRetirePerson(sheet, personId);
  const unretire = useUnretirePerson(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    retire.reset();
    unretire.reset();
  };
  const acted = useRowAction(personId, changed);
  const shown = useColumnShown();
  return (
    <td>
      {shown('retired') && <>Retired <span data-testid="person-retired"><Fig>{person?.retired ? 'yes' : 'no'}</Fig></span>{' '}</>}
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
      </button>{' '}
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() => {
          acted();
          unretire.mutate();
        }}
      >
        Unretire
      </button>
      {(person?.retirements ?? []).map((r, i) => (
        <div key={i} data-testid="person-retirement-line">
          {r.from} to {r.to}
        </div>
      ))}
      {(invalid || retire.isError || unretire.isError) && (
        <p data-testid="person-error">
          {invalid
            ? 'A retirement date is YYYY-MM-DD.'
            : unretire.isError
              ? 'Could not unretire the person: they are not retired.'
              : 'Could not retire the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 30, Component: PersonRetire });
