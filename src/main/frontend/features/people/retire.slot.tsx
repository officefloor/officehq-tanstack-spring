import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from './columns';
import { usePersonRowAction } from './usePersonRowAction';
import { peopleKey, type PersonView } from './usePeople';

function RetiredHead() {
  return <th>Retired</th>;
}

// Whether the person is retired and from when, and the date and button that retire them. A blank
// date takes the sheet's today, decided by the server. A person with a retirement date set counts
// as retired at once, whatever the date. Unretiring a retired person (on the sheet's today) keeps
// the retirement as a past one, shown one line each.
function PersonRetired({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showColumn = useColumnShown(user, 'retired');
  const [date, setDate] = useState('');
  const queryClient = useQueryClient();

  const retire = useSingleFlightMutation({
    mutationFn: (from: string) =>
      postJson<PersonView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/retire`,
        { date: from || null, user },
      ),
    onSuccess: async () => {
      setDate('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const unretire = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PersonView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/unretire`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const announce = usePersonRowAction(person.id, () => {
    retire.reset();
    unretire.reset();
  });

  return (
    <td>
      {showColumn && <span data-testid="person-retired">{person.retired ? 'yes' : 'no'}</span>}{' '}
      <span data-testid="person-retired-from">{person.retiredFrom ?? ''}</span>{' '}
      <input
        type="date"
        data-testid="person-retire-date"
        aria-label="Retire from"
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
          announce();
          retire.reset();
          unretire.reset();
          retire.mutate(date.trim());
        }}
      >
        Retire
      </button>{' '}
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() => {
          announce();
          retire.reset();
          unretire.reset();
          unretire.mutate();
        }}
      >
        Unretire
      </button>
      {(person.pastRetirements ?? []).map((r, i) => (
        <div key={i} data-testid="person-retirement-line">
          {r.from} to {r.to}
        </div>
      ))}
      {retire.isError && (
        <p role="alert" data-testid="person-error">
          The person could not be retired.
        </p>
      )}
      {unretire.isError && (
        <p role="alert" data-testid="person-error">
          Only a retired person can be unretired.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 40, Component: RetiredHead }),
  PersonCells.fill({ order: 40, Component: PersonRetired }),
];
