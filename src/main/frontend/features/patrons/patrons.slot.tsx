import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useSheetToday } from '../sheet/sheetQuery';
import { addPatron, patronsKey, usePatrons } from './patronsQuery';

// The "Patrons" and "Backing" columns of the people table: the people this person has named as
// patrons (names sorted, comma separated) with a picker that adds one more, and their backing —
// the sum of their patrons' SETTLED claims dated within the 90 days up to and including the sheet's
// today, each at its frozen (settled) figure; 0.00 with none.

/** How many days back (counting today) a patron's settled claim counts toward backing. */
const BACKING_DAYS = 90;

/** The first date (yyyy-MM-dd) of the backing window ending on `today`. */
function backingFrom(today: string): string {
  const d = new Date(`${today}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - (BACKING_DAYS - 1));
  return d.toISOString().slice(0, 10);
}

/** A person's backing in cents: their patrons' recent settled figures added up. */
function backingCents(patrons: Person[], claims: Claim[], today: string): number {
  const ids = new Set(patrons.map((p) => p.id));
  const from = backingFrom(today);
  return claims
    .filter((c) => ids.has(c.personId) && c.status === 'SETTLED' && c.settledDue !== null)
    .filter((c) => c.date >= from && c.date <= today)
    .reduce((sum, c) => sum + toCents(c.settledDue as string), 0);
}
function PatronCells({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const people = usePeople(sheetId, user, true);
  const links = usePatrons(sheetId, user);
  const claims = useClaims(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const [chosen, setChosen] = useState('');
  const [error, setError] = useState('');

  const add = useSingleMutation({
    mutationFn: (patronId: number) => addPatron(sheetId, person.id, patronId, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: patronsKey(sheetId) });
      setChosen('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That person cannot be added as a patron (themselves, or already a patron).'
          : 'The patron could not be added.',
      ),
  });

  const everyone = people.data ?? [];
  const patrons = links.data
    ? links.data
        .filter((l) => l.personId === person.id)
        .map((l) => everyone.find((p) => p.id === l.patronId))
        .filter((p): p is Person => p !== undefined)
    : [];
  const names = patrons.map((p) => p.name).sort((a, b) => a.localeCompare(b));

  let backing = '';
  if (links.data && claims.data && today) {
    backing = formatCents(backingCents(patrons, claims.data, today));
  }

  return (
    <>
      <td>
        <span data-testid="person-patrons">{names.join(', ')}</span>{' '}
        <select
          data-testid="person-patron-select"
          aria-label="Patron"
          value={chosen}
          onChange={(e) => {
            setChosen(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose…</option>
          {everyone
            .filter((p) => p.id !== person.id)
            .map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
        </select>{' '}
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() => {
            setError('');
            if (chosen === '') {
              setError('Choose a person to add as a patron.');
              return;
            }
            add.mutate(Number(chosen));
          }}
        >
          Add patron
        </button>
        {error && (
          <span data-testid="person-patron-error" role="alert">
            {error}
          </span>
        )}
      </td>
      <td data-testid="person-backing">{backing}</td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 50, Component: () => (<><th>Patrons</th><th>Backing</th></>) }),
  PersonColumnCells.fill({ order: 50, Component: PatronCells }),
];
