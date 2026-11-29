import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims, type Claim } from '../claims/claims';
import { usePeople, type Person } from '../people/people';
import { personParts, trimmedSum } from './due.slot';
import { useFloor, useLate } from '../settings/settings';
import { type Late, format, useRates, type Rate, type OnDate } from './rates';
import { useFigures } from '../locale/locale';

export type Split = { settled: bigint; open: bigint };

/** A person's due-total split, in hundredths, before the cap and untrimmed: the due of their counted SETTLED claims
 *  (at their frozen figures, corrections included) and of their counted OPEN and PENDING claims — the same claims and
 *  figures the due-total adds up, so the two add up to it (a claim with no figure adds nothing). */
export function personSplit(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, late: Late,
                            people?: Person[]): Split {
  let settled = 0n;
  let open = 0n;
  for (const { claim: c, part } of personParts(person, claims, rates, floor, late, people)) {
    const due = part ?? 0n;
    if (c.status === 'SETTLED') settled += due;
    else open += due;
  }
  return { settled, open };
}

/** Every person's settled-total and open-total, untrimmed, in list order: so a sheet, or a tree of sheets, can trim
 *  over all its people at once. */
export function splitFigures(people: Person[], claims: Claim[], rates: Rate[] | undefined, floor: OnDate,
                             late: Late): { settled: bigint[]; open: bigint[] } {
  const all = people.map((p) => personSplit(p, claims, rates, floor, late, people));
  return { settled: all.map((x) => x.settled), open: all.map((x) => x.open) };
}

/** The sheet's settled-total and open-total: everyone's added up, each trimmed ({@link trimmedSum}) of the single
 *  highest and lowest person's figure when three or more people have one. */
export function sheetSplit(people: Person[], claims: Claim[], rates: Rate[] | undefined, floor: OnDate, late: Late): Split {
  const f = splitFigures(people, claims, rates, floor, late);
  return { settled: trimmedSum(f.settled), open: trimmedSum(f.open) };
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
  const people = usePeople(sheet).data;
  const person = people?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const s = person ? personSplit(person, claims, rates, floor, late, people) : { settled: 0n, open: 0n };
  return (
    <>
      <td data-testid="person-settled-total">{fig(format(s.settled))}</td>
      <td data-testid="person-open-total">{fig(format(s.open))}</td>
    </>
  );
}

// The sheet's settled-total and open-total: everyone's added up, trimmed.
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
