import { Col } from '../columns/columns';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { formatCents, toCents, useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { nameShown, usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useSheetToday } from '../sheet/sheetQuery';
import { addPatron, patronsKey, usePatrons } from './patronsQuery';

// The "Patrons" and "Backing" columns of the people table: the people this person has named as
// patrons, each with their share (`<name> <share>`, sorted by name, comma separated) with a picker
// that adds one more, and their backing. Shares split 100.00 equally among the patrons in the order
// named, each rounded half to even to two decimals, the remainder going to the first-named patron.
// A patron's figure is the sum of their SETTLED claims dated within the 90 days up to and including
// the sheet's today, each at its frozen (settled) figure; backing is the sum over the patrons of
// figure × share / 100, rounded half to even to cents; 0.00 with none.

/** How many days back (counting today) a patron's settled claim counts toward backing. */
const BACKING_DAYS = 90;

/** The first date (yyyy-MM-dd) of the backing window ending on `today`. */
function backingFrom(today: string): string {
  const d = new Date(`${today}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - (BACKING_DAYS - 1));
  return d.toISOString().slice(0, 10);
}

/** `n / d` (d > 0) rounded half to even to a whole number. */
function divHalfEven(n: number, d: number): number {
  const q = Math.floor(n / d);
  const r = n - q * d;
  if (2 * r > d || (2 * r === d && q % 2 !== 0)) return q + 1;
  return q;
}

/** The patrons' shares in hundredths (10000 = 100.00), in the order the patrons were named. */
function shares(count: number): number[] {
  if (count === 0) return [];
  const each = divHalfEven(10000, count);
  const result = Array.from({ length: count }, () => each);
  result[0] += 10000 - each * count;
  return result;
}

/** A patron's figure in cents: their settled figures in the backing window added up. */
function figureCents(patronId: number, claims: Claim[], today: string): number {
  const from = backingFrom(today);
  return claims
    .filter((c) => c.personId === patronId && c.status === 'SETTLED' && c.settledDue !== null)
    .filter((c) => c.date >= from && c.date <= today)
    .reduce((sum, c) => sum + toCents(c.settledDue as string), 0);
}

/** A person's backing in cents: each patron's figure times their share / 100, rounded half to even. */
function backingCents(patrons: { person: Person; share: number }[], claims: Claim[], today: string): number {
  const scaled = patrons.reduce((sum, p) => sum + figureCents(p.person.id, claims, today) * p.share, 0);
  return divHalfEven(scaled, 10000);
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
  const named = links.data
    ? links.data
        .filter((l) => l.personId === person.id)
        .map((l) => everyone.find((p) => p.id === l.patronId))
        .filter((p): p is Person => p !== undefined)
    : [];
  const split = shares(named.length);
  const patrons = named.map((p, i) => ({ person: p, share: split[i] }));
  const names = [...patrons]
    .sort((a, b) => a.person.name.localeCompare(b.person.name))
    .map((p) => `${nameShown(p.person)} ${formatCents(p.share)}`);

  let backing = '';
  if (links.data && claims.data && today) {
    backing = formatCents(backingCents(patrons, claims.data, today));
  }

  return (
    <>
      <td>
        <Col id="patrons"><span data-testid="person-patrons">{names.join(', ')}</span>{' '}</Col>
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
      <Col id="backing"><td data-testid="person-backing">{backing}</td></Col>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 50, Component: () => (<><th>Patrons</th><Col id="backing"><th>Backing</th></Col></>) }),
  PersonColumnCells.fill({ order: 50, Component: PatronCells }),
];
