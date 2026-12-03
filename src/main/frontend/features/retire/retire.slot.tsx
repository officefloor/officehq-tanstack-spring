import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { usePeople, useRetirePerson, useUnretirePerson } from '../people/usePeople';

function RetiredHead() {
  return <th>Retired</th>;
}

/**
 * Whether the person is retired and from when, their past retirements (one line each, from its
 * date to the day they were unretired), the control that retires them from a date (blank: the
 * sheet's today) and the one that unretires them. A refused retirement or unretirement shows the
 * person's error, which the next action on the row or a change of the date clears.
 */
function PersonRetired({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const retire = useRetirePerson(sheetId, personId);
  const retireOnce = useSubmitOnce(retire);
  const unretire = useUnretirePerson(sheetId, personId);
  const unretireOnce = useSubmitOnce(unretire);
  const touchRow = usePersonRowAction(sheetId, personId, () => {
    retire.reset();
    unretire.reset();
  });
  const [date, setDate] = useState('');
  const showRetired = useColumnShown(sheetId, 'retired');
  return (
    <td data-testid="person-retirement">
      {showRetired && <><span data-testid="person-retired">{person?.retired ? 'yes' : 'no'}</span>{' '}</>}
      from <span data-testid="person-retired-from">{person?.retiredFrom ?? ''}</span>{' '}
      {(person?.pastRetirements ?? []).map((r, i) => (
        <div key={i} data-testid="person-retirement-line">
          {r.from} to {r.to}
        </div>
      ))}
      <input
        data-testid="person-retire-date"
        placeholder="yyyy-mm-dd"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          retire.reset();
          unretire.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() => {
          touchRow();
          retireOnce(date.trim(), { onSuccess: () => setDate('') });
        }}
      >
        Retire
      </button>{' '}
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() => {
          touchRow();
          unretireOnce(undefined);
        }}
      >
        Unretire
      </button>
      {unretire.isError && (
        <p role="alert" data-testid="person-error">
          The person is not retired, so cannot be unretired.
        </p>
      )}
      {retire.isError && (
        <p role="alert" data-testid="person-error">
          {retire.error instanceof HttpError && retire.error.status === 400
            ? 'Enter a retirement date as yyyy-mm-dd.'
            : 'The person could not be retired.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 40, Component: RetiredHead }),
  PersonRow.fill({ order: 40, Component: PersonRetired }),
];
