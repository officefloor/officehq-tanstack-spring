import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { counts, useClaims, type Claim } from '../claims/claims';
import { gradesOf, heldOf, usePeople, type Person } from '../people/people';
import { useFloor, useLate } from '../settings/settings';
import { claimDue, type Late, format, useRates, type Rate, type OnDate } from './rates';
import { useFigures } from '../locale/locale';

export type Split = { settled: bigint; open: bigint };

/** A person's due-total split, in hundredths, before the cap and untrimmed: the due of their counted SETTLED claims
 *  (at their frozen figures, corrections included) and of their counted OPEN and PENDING claims — the same claims and
 *  figures the due-total adds up, so the two add up to it (a claim with no figure adds nothing). */
export function personSplit(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, late: Late): Split {
  const held = heldOf(person);
  const grades = gradesOf(person);
  let settled = 0n;
  let open = 0n;
  for (const c of claims) {
    if (c.personId !== person.id || !counts(c, held)) continue;
    const due = claimDue(c, grades, rates, floor, late) ?? 0n;
    if (c.status === 'SETTLED') settled += due;
    else open += due;
  }
  return { settled, open };
}

/** The sheet's settled-total and open-total: everyone's added up (not trimmed). */
export function sheetSplit(people: Person[], claims: Claim[], rates: Rate[] | undefined, floor: OnDate, late: Late): Split {
  return people.reduce<Split>((s, p) => {
    const x = personSplit(p, claims, rates, floor, late);
    return { settled: s.settled + x.settled, open: s.open + x.open };
  }, { settled: 0n, open: 0n });
}

function SplitHead() {
  return (
    <>
      <th>Settled total</th>
      <th>Open total</th>
    </>
  );
}

// A person's settled-total and open-total.
function PersonSplit({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const person = usePeople(sheet).data?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const s = person ? personSplit(person, claims, rates, floor, late) : { settled: 0n, open: 0n };
  return (
    <>
      <td data-testid="person-settled-total">{fig(format(s.settled))}</td>
      <td data-testid="person-open-total">{fig(format(s.open))}</td>
    </>
  );
}

// The sheet's settled-total and open-total: everyone's added up.
function SplitTotals({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const people = usePeople(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const s = sheetSplit(people, claims, rates, floor, late);
  return (
    <p>
      Settled total: <strong data-testid="rollup-settled-total">{fig(format(s.settled))}</strong>, open total:{' '}
      <strong data-testid="rollup-open-total">{fig(format(s.open))}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 16.5, Component: SplitHead }),
  PersonCells.fill({ order: 16.5, Component: PersonSplit }),
  HomePage.fill({ order: 31.5, Component: SplitTotals }),
];
