import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { usePeople, useRetirePerson } from '../people/usePeople';

function RetiredHead() {
  return <th>Retired</th>;
}

/**
 * Whether the person is retired and from when, and the control that retires them from a date
 * (blank: the sheet's today). A refused retirement shows the person's error, which the next press
 * or a change of the date clears.
 */
function PersonRetired({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const retire = useRetirePerson(sheetId, personId);
  const retireOnce = useSubmitOnce(retire);
  const touchRow = usePersonRowAction(sheetId, personId, retire.reset);
  const [date, setDate] = useState('');
  return (
    <td data-testid="person-retirement">
      <span data-testid="person-retired">{person?.retired ? 'yes' : 'no'}</span>{' '}
      from <span data-testid="person-retired-from">{person?.retiredFrom ?? ''}</span>{' '}
      <input
        data-testid="person-retire-date"
        placeholder="yyyy-mm-dd"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          retire.reset();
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
      </button>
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
