import { useFigure } from '../locale/useLocale';
import { useColumnShown } from '../columns/useColumns';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Claim } from '../claims/useClaims';
import { useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { nameWithGrade, usePeople } from '../people/usePeople';
import { hundredths, showHundredths } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';
import { patronsKey, usePatrons } from './usePatrons';

/**
 * A person's patrons, each with their share (<name> (<grade today>) <share>, sorted by name, comma and space
 * separated), and their backing: over the patrons, each patron's figure (their SETTLED claims dated
 * within the 90 days up to and including the sheet's today, each at its frozen figure) times their
 * share divided by 100, added up and rounded half to even (0.00 with none). Shares split 100.00
 * equally in the order the patrons were named, each rounded half to even, the remainder going to
 * the first-named. A patron is named one
 * at a time; naming the person themselves or someone already their patron is refused, and shows
 * the row's patron error until the choice is changed or a patron is added again.
 */
/** A yyyy-mm-dd date moved on a number of days. */
function addDays(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
}

/** A whole number divided by a positive one, rounded half to even. */
function divHalfEven(n: bigint, d: bigint): bigint {
  const neg = n < 0n;
  const abs = neg ? -n : n;
  let q = abs / d;
  const twice = (abs % d) * 2n;
  if (twice > d || (twice === d && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/**
 * The patrons' shares (hundredths of a percent), in the order they were named: 100.00 split
 * equally, each rounded half to even, the remainder to the first-named.
 */
export function sharesOf(count: number): bigint[] {
  if (count === 0) return [];
  const each = divHalfEven(10000n, BigInt(count));
  const shares = Array.from({ length: count }, () => each);
  shares[0] = 10000n - each * BigInt(count - 1);
  return shares;
}

/** A patron's figure (hundredths): their SETTLED claims dated in the 90 days up to today, frozen. */
function figureOf(patronId: number, claims: Claim[], today: string): bigint {
  const from = addDays(today, -89);
  return claims
    .filter((c) => c.personId === patronId && c.status === 'SETTLED' && c.date >= from && c.date <= today)
    .reduce((sum, c) => sum + (c.settledDue === null ? 0n : hundredths(c.settledDue)), 0n);
}

/** The backing (hundredths): each patron's figure times their share over 100, summed, rounded half to even. */
function backingOf(patronIds: number[], shares: bigint[], claims: Claim[], today: string | undefined): bigint {
  if (today === undefined) return 0n;
  const exact = patronIds.reduce((sum, id, i) => sum + figureOf(id, claims, today) * shares[i], 0n);
  return divHalfEven(exact, 10000n);
}

function PersonPatrons({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shown = useColumnShown(sheetId, user);
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const patronIds = (usePatrons(sheetId).data ?? []).filter((p) => p.personId === person.id).map((p) => p.patronId);
  const shares = sharesOf(patronIds.length);
  const today = useSheetToday(sheetId);
  const patronNames = patronIds
    .map((id, i) => ({ person: people.find((p) => p.id === id), share: shares[i] }))
    .filter((p): p is { person: Person; share: bigint } => p.person !== undefined)
    .sort((a, b) => (a.person.name < b.person.name ? -1 : a.person.name > b.person.name ? 1 : 0))
    .map((p) => `${nameWithGrade(p.person, today)} ${showHundredths(p.share)}`);

  const claims = useClaims(sheetId).data ?? [];
  const backing = backingOf(patronIds, shares, claims, today);

  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: { patronId: number; user: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/patrons`, body),
    onSuccess: () => {
      setChosen('');
      return queryClient.invalidateQueries({ queryKey: patronsKey(sheetId) });
    },
  });

  return (
    <>
      {shown('patrons') && <td data-testid="person-patrons">{patronNames.join(', ')}</td>}
      {shown('backing') && <td data-testid="person-backing">{fig(showHundredths(backing))}</td>}
      <td>
        <select
          data-testid="person-patron-select"
          value={chosen}
          onChange={(e) => {
            add.reset();
            setChosen(e.target.value);
          }}
        >
          <option value="">Choose a patron</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() => submit({ patronId: Number(chosen), user })}
        >
          Add patron
        </button>
        {add.isError && <span role="alert" data-testid="person-patron-error"> The patron could not be added.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 50,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('patrons') && <th>Patrons</th>}
        {shown('backing') && <th>Backing</th>}
        <th />
      </>
      );
    },
  }),
  PersonCells.fill({ order: 50, Component: PersonPatrons }),
];
