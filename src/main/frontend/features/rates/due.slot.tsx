import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { counts, useClaims, type Claim } from '../claims/claims';
import { gradesOf, heldOf, usePeople, type Person } from '../people/people';
import { useSheetToday } from '../sheet/today';
import { useFloor, useLate } from '../settings/settings';
import { NA, claimDue, type Late, format, rateOn, useRates, type Rate } from './rates';

/** A person's due-total in hundredths: the sum of their counted (OPEN, PENDING and SETTLED; not an open one dated within a hold) claims' already-rounded due
 *  figures — a settled claim's fixed figure, else the figure a statement bound it to, otherwise its live due — 0.00
 *  with nothing that counts. It is undefined (n/a) when the grade in force on the sheet's today has no rate then, unless
 *  a counted claim has a figure (a fixed one, or a live one at a grade dated before):
 *  then it is the sum of the figures there are. */
export function personDue(person: Person, claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                   floor: string, late: Late): bigint | undefined {
  const held = heldOf(person);
  const mine = claims.filter((c) => c.personId === person.id && counts(c, held));
  const rateToday = rateOn(rates, person.grade, today);
  const dues = mine.map((c) => claimDue(c, gradesOf(person), rates, floor, late));
  if (rateToday === undefined && dues.every((d) => d === undefined)) return undefined;
  return dues.reduce<bigint>((s, d) => s + (d ?? 0n), 0n);
}

/** The sheet's due-total in hundredths: everyone's due-total added up, skipping those that are n/a. */
export function sheetDue(people: Person[], claims: Claim[], rates: Rate[] | undefined, today: string | undefined,
                         floor: string, late: Late): bigint {
  return people.reduce((s, p) => s + (personDue(p, claims, rates, today, floor, late) ?? 0n), 0n);
}

function DueHead() {
  return <th>Due</th>;
}

// A person's due-total: the sum of their claims' due figures; n/a when their grade has no rate on the sheet's today and no settled figure.
function PersonDue({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const today = useSheetToday(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const due = person && personDue(person, claims.data ?? [], rates.data, today, floor, late);
  return <td data-testid="person-due-total">{due === undefined ? NA : format(due)}</td>;
}

// The sheet's due-total: everyone's due-total added up, skipping those that are n/a.
function DueTotal({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const claims = useClaims(sheet);
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const total = sheetDue(people.data ?? [], claims.data ?? [], rates, today, floor, late);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{format(total)}</strong>
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 15, Component: DueHead }),
  PersonCells.fill({ order: 15, Component: PersonDue }),
  HomePage.fill({ order: 31, Component: DueTotal }),
];
