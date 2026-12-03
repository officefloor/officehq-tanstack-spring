import { useState, type ChangeEvent } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { useHoldPerson, usePeople } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';

function HoldHead() {
  return <th>Hold</th>;
}

/**
 * Whether the person has any hold, each hold they have (from - to, blank: open ended), and the
 * control that adds a hold from a date (blank: the sheet's today) to an optional to-date. A hold
 * ends on its to-date; there is no release. A refused hold shows the person's error, which the next
 * press or a change of either date clears.
 */
function PersonHold({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const hold = useHoldPerson(sheetId, personId);
  const holdOnce = useSubmitOnce(hold);
  const touchRow = usePersonRowAction(sheetId, personId, hold.reset);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const field = (set: (v: string) => void) => (e: ChangeEvent<HTMLInputElement>) => {
    set(e.target.value);
    hold.reset();
  };
  const showHold = useColumnShown(sheetId, 'hold');
  return (
    <td data-testid="person-holding">
      {showHold && <span data-testid="person-hold">{person?.held ? 'yes' : 'no'}</span>}
      <ul>
        {(person?.holds ?? []).map((h, i) => (
          <li key={i} data-testid="person-hold-line">
            {h.from} – {h.to ?? ''}
          </li>
        ))}
      </ul>
      <input data-testid="person-hold-from" placeholder="from yyyy-mm-dd" value={from} onChange={field(setFrom)} />{' '}
      <input data-testid="person-hold-to" placeholder="to yyyy-mm-dd" value={to} onChange={field(setTo)} />{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending || person === undefined}
        onClick={() => {
          touchRow();
          holdOnce({ from: from.trim(), to: to.trim() }, {
            onSuccess: () => {
              setFrom('');
              setTo('');
            },
          });
        }}
      >
        Hold
      </button>
      {hold.isError && (
        <p role="alert" data-testid="person-error">
          {hold.error instanceof HttpError && hold.error.status === 400
            ? 'Enter hold dates as yyyy-mm-dd, the to-date not before the from-date.'
            : 'The person could not be put on hold.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 45, Component: HoldHead }),
  PersonRow.fill({ order: 45, Component: PersonHold }),
];
