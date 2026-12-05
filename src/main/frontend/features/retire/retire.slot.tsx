import { Col } from '../columns/columns';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { peopleKey, retirePerson, unretirePerson } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';
import { useShowRetired } from './showRetired';
import { poolsKey } from '../pools/poolsQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The "Retired" column of the people table: whether the person is retired and from when, and a
// date (blank for the sheet's today) with the button that retires them from it, the button that
// unretires them, and their past retirements, one line each.
function RetireCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [from, setFrom] = useState('');
  const [error, setError] = useRowError(person.id);

  const retire = useSingleMutation({
    mutationFn: (date: string) => retirePerson(sheetId, person.id, date, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      // A retired member's share no longer counts toward a pool's total.
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setFrom('');
    },
    onError: () => setError('The person could not be retired.'),
  });

  const unretire = useSingleMutation({
    mutationFn: () => unretirePerson(sheetId, person.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: () => setError('Only a retired person can be unretired.'),
  });

  return (
    <td>
      <Col id="retired"><span data-testid="person-retired">{person.retired ? 'yes' : 'no'}</span>{' '}</Col>
      <span data-testid="person-retired-from">{person.retiredFrom ?? ''}</span>{' '}
      <input
        data-testid="person-retire-date"
        aria-label="Retire from"
        placeholder="yyyy-mm-dd"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-retire"
        disabled={retire.isPending}
        onClick={() => {
          setError('');
          const date = from.trim();
          if (date !== '' && !DATE.test(date)) {
            setError('A retirement date is yyyy-mm-dd.');
            return;
          }
          retire.mutate(date);
        }}
      >
        Retire
      </button>{' '}
      <button
        type="button"
        data-testid="person-unretire"
        disabled={unretire.isPending}
        onClick={() => {
          setError('');
          unretire.mutate();
        }}
      >
        Unretire
      </button>
      {person.pastRetirements.map((r, i) => (
        <div key={i} data-testid="person-retirement-line">
          {r.from} to {r.to}
        </div>
      ))}
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

// The "show retired" toggle: retired people are left out of the list unless it is on.
function ShowRetiredToggle() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [showRetired, setShowRetired] = useShowRetired();

  if (!user || !sheet.data) return null;

  return (
    <label>
      <input
        type="checkbox"
        data-testid="show-retired"
        checked={showRetired}
        onChange={(e) => setShowRetired(e.target.checked ? true : undefined)}
      />{' '}
      Show retired
    </label>
  );
}

export const contributions = [
  HomeMain.fill({ order: 5, Component: ShowRetiredToggle }),
  PersonColumnHeads.fill({ order: 40, Component: () => <th>Retired</th> }),
  PersonColumnCells.fill({ order: 40, Component: RetireCell }),
];
