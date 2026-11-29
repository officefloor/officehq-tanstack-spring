import { useColumnShown } from '../columns/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import { addDays } from '../overdue/overdue';
import { claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { gradesOf, peopleKey, shownName, usePeople, type Person } from './people';
import { useFigures } from '../locale/locale';

/** How many days, up to and including the sheet's today, a settled claim stays in its patrons' backing. */
const BACKING_DAYS = 90;

/** Rounds n / d (d > 0) half to even, to a whole number. */
function divHalfEven(n: bigint, d: bigint): bigint {
  const neg = n < 0n;
  const abs = neg ? -n : n;
  let q = abs / d;
  const r = (abs % d) * 2n;
  if (r > d || (r === d && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** Shares (in hundredths) of 100.00 split equally among `count` patrons in the order named: each rounded half to
 *  even, the remainder going to the first-named. */
export function patronShares(count: number): bigint[] {
  if (count === 0) return [];
  const each = divHalfEven(10000n, BigInt(count));
  const shares = Array.from({ length: count }, () => each);
  shares[0] += 10000n - each * BigInt(count);
  return shares;
}

function PatronsHead() {
  const showPatrons = useColumnShown('patrons');
  return (
    <>
      {showPatrons && <th>Patrons</th>}
      <th>Backing</th>
    </>
  );
}

// A person's patrons (names, sorted), and the action that names one more, one at a time: any other person on the
// sheet, not one already named. Each patron carries a share of 100.00 (see patronShares), shown as "<name> <share>".
// Their backing is the sum over the patrons of the patron's figure times their share divided by 100, rounded half to
// even: a patron's figure is their SETTLED claims dated within the 90 days up to and including the sheet's today, each
// at its frozen figure (skipping one that is n/a); 0.00 with none.
function PersonPatrons({ sheet, personId }: { sheet: string; personId: number }) {
  const showPatrons = useColumnShown('patrons');
  const showBacking = useColumnShown('backing');
  const fig = useFigures();
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const [chosen, setChosen] = useState('');
  const once = useSubmitOnce();
  const add = useMutation({
    mutationFn: (patronId: number) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/patrons`, { patronId }),
    onSuccess: async () => {
      setChosen('');
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });

  const all = people.data ?? [];
  const person = all.find((p) => p.id === personId);
  // in the order named, each with their share
  const patrons = (person?.patronIds ?? []).flatMap((id) => all.filter((p) => p.id === id));
  const shares = patronShares(patrons.length);
  const named = patrons
    .map((p, i) => ({ name: p.name, shown: shownName(p), share: shares[i] }))
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0));
  const from = today === undefined ? undefined : addDays(today, -(BACKING_DAYS - 1));
  const weighted = patrons.reduce((s, p, i) => {
    const recent = (claims.data ?? []).filter(
      (c) => c.personId === p.id && c.status === 'SETTLED' && from !== undefined && today !== undefined
        && c.date >= from && c.date <= today,
    );
    const figure = recent.reduce((t, c) => t + (claimDue(c, gradesOf(p), rates.data, floor, late) ?? 0n), 0n);
    return s + figure * shares[i];
  }, 0n);
  const backing = divHalfEven(weighted, 10000n);
  const others = all.filter((p) => p.id !== personId);

  return (
    <>
      {showPatrons && <td data-testid="person-patrons">{named.map((n) => `${n.shown} ${format(n.share)}`).join(', ')}</td>}
      <td>
        {showBacking && <><span data-testid="person-backing">{fig(format(backing))}</span>{' '}</>}
        <select
          data-testid="person-patron-select"
          value={chosen}
          onChange={(e) => {
            setChosen(e.target.value);
            add.reset();
          }}
        >
          <option value="">Patron…</option>
          {others.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>
        <button
          type="button"
          data-testid="person-patron-add"
          disabled={add.isPending}
          onClick={() =>
            once(() => {
              add.reset();
              return add.mutateAsync(Number(chosen));
            })
          }
        >
          Add patron
        </button>
        {add.isError && (
          <span data-testid="person-patron-error" role="alert">
            {' '}Choose another person on the sheet who is not already a patron.
          </span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 37, Component: PatronsHead }),
  PersonCells.fill({ order: 37, Component: PersonPatrons }),
];
