import { useState } from 'react';
import { useColumnShown } from './columns';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { DATE } from '../claims/claims';
import { useHoldPerson, usePeople } from './people';
import { Fig } from '../locale/Fig';

/** A person's holds: whether they have any, each hold's dates, and the from- and to-date and button that add one. */
function PersonHold({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const hold = useHoldPerson(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    hold.reset();
  };
  const acted = useRowAction(personId, changed);
  const shown = useColumnShown();
  return (
    <td>
      {shown('hold') && <>Held <span data-testid="person-hold"><Fig>{person?.held ? 'yes' : 'no'}</Fig></span>{' '}</>}
      {person && person.holds.length > 0 && (
        <ul>
          {person.holds.map((h, i) => (
            <li key={i} data-testid="person-hold-line">
              from {h.from ?? 'the start'} to {h.to ?? 'open'}
            </li>
          ))}
        </ul>
      )}
      <input
        data-testid="person-hold-from"
        placeholder="From YYYY-MM-DD (today)"
        size={12}
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          changed();
        }}
      />{' '}
      <input
        data-testid="person-hold-to"
        placeholder="To YYYY-MM-DD (open)"
        size={12}
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending || !person}
        onClick={() => {
          acted();
          const f = from.trim();
          const t = to.trim();
          if (!DATE.test(f) || !DATE.test(t) || (f !== '' && t !== '' && t < f)) {
            setInvalid(true);
            return;
          }
          hold.mutate({ from: f, to: t }, {
            onSuccess: () => {
              setFrom('');
              setTo('');
            },
          });
        }}
      >
        Hold
      </button>
      {(invalid || hold.isError) && (
        <p data-testid="person-error">
          {invalid ? 'A hold is from YYYY-MM-DD to an optional later YYYY-MM-DD.' : 'Could not hold the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 40, Component: PersonHold });
