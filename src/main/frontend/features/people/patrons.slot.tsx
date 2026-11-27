import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from './columns';
import { useSettings } from '../access/useAccess';
import { useClaims } from '../claims/useClaims';
import { addDays, claimDue, format, hundredths, useLate, useRates } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { gradeOn, nameWithGrade, peopleKey, usePeople, type PersonView } from './usePeople';

/** Hundredths divided by a whole number, rounded half to even. */
function divideHalfEven(value: bigint, by: bigint): bigint {
  let q = value / by;
  const twice = (value % by) * 2n;
  if (twice > by || (twice === by && q % 2n === 1n)) q += 1n;
  return q;
}

/**
 * The patrons' shares in hundredths, in the order they were named: 100.00 split equally, each share
 * rounded half to even to two decimals, the remainder going to the first-named patron.
 */
export function patronShares(count: number): bigint[] {
  if (count === 0) return [];
  const each = divideHalfEven(10000n, BigInt(count));
  const shares = Array.from({ length: count }, () => each);
  shares[0] += 10000n - each * BigInt(count);
  return shares;
}

function PatronsHead({ user }: { sheetId: string; user: string }) {
  const showBacking = useColumnShown(user, 'backing');
  return (
    <>
      <th>Patrons</th>
      {showBacking && <th>Backing</th>}
    </>
  );
}

// The person's patrons (each as "<name> <share>", sorted by name), a picker that names one more, and
// their backing: over the patrons, each patron's settled figures over their SETTLED claims dated
// within the 90 days up to and including the sheet's today, times their share divided by 100, added
// up exactly and rounded half to even (0.00 with none). The server refuses the person
// themselves and a patron they already have.
function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showPatrons = useColumnShown(user, 'patrons');
  const showBacking = useColumnShown(user, 'backing');
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const [patronId, setPatronId] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (id: number | null) =>
      id === null
        ? Promise.reject(new Error('no patron chosen'))
        : postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/patrons`, {
        patronId: id,
        user,
      }),
    onSuccess: async () => {
      setPatronId('');
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
  });

  const everyone = people.data ?? [];
  const patrons = person.patronIds
    .map((id) => everyone.find((p) => p.id === id))
    .filter((p): p is PersonView => p !== undefined);
  const shares = patronShares(patrons.length);
  const labels = patrons
    .map((p, i) => ({ name: p.name, label: `${nameWithGrade(p)} ${format(shares[i])}` }))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
    .map((x) => x.label);
  // Only the patrons' SETTLED claims dated within the 90 days up to and including the sheet's today
  // count, each at its frozen figure (n/a skipped). Figure cents x share hundredths-of-a-percent is
  // in 1/10000 of a cent; the sum is rounded once.
  const windowStart = today ? addDays(today, -89) : '';
  const exact = patrons.reduce((total, p, i) => {
    const figure = (claims.data ?? [])
      .filter((c) => c.personId === p.id && c.status === 'SETTLED' && !!today && c.date >= windowStart && c.date <= today)
      .map((c) => claimDue(c, rates.data, gradeOn(p, c.date), floor, late))
      .filter((v) => v !== 'n/a')
      .reduce((s, v) => s + hundredths(v), 0n);
    return total + figure * shares[i];
  }, 0n);
  const backing = format(exact < 0n ? -divideHalfEven(-exact, 10000n) : divideHalfEven(exact, 10000n));

  return (
    <>
      <td>
        {showPatrons && <span data-testid="person-patrons">{labels.join(', ')}</span>}{' '}
        <select
          data-testid="person-patron-select"
          aria-label="Patron"
          value={patronId}
          onChange={(e) => {
            setPatronId(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a patron</option>
          {everyone.map((p) => (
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
            add.reset();
            add.mutate(patronId === '' ? null : Number(patronId));
          }}
        >
          Add patron
        </button>
        {add.isError && (
          <p role="alert" data-testid="person-patron-error">
            The patron could not be added.
          </p>
        )}
      </td>
      {showBacking && <td data-testid="person-backing">{backing}</td>}
    </>
  );
}

export const contributions = [
  PersonHead.fill({ order: 50, Component: PatronsHead }),
  PersonCells.fill({ order: 50, Component: PersonPatrons }),
];
