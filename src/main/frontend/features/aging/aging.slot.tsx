import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { counts, isOpen, useClaims, type Claim } from '../claims/claims';
import { gradesOf, heldOf, usePeople, type Person } from '../people/people';
import { claimDue, format, useRates, type Grace, type OnDate, type Rate } from '../rates/rates';
import { useFloor, useLate, useTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { useFigures } from '../locale/locale';

/** Whole days from one date (YYYY-MM-DD) to another; worked in UTC so no time zone shifts it. */
function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

export type Aged = { upTo30: bigint; upTo60: bigint; over60: bigint };

/** A person's OPEN and PENDING claims that count, their dues in hundredths (late charges included; an n/a due adds
 *  nothing) split by the claim's age on the sheet's today: 0–30 days (a claim dated after today included), 31–60, 61+. */
export function personAged(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, terms: number,
                           today: string | undefined, latePct: OnDate, policyDate?: string, grace?: Grace, rounding?: OnDate): Aged {
  const aged: Aged = { upTo30: 0n, upTo60: 0n, over60: 0n };
  if (today === undefined) return aged;
  const held = heldOf(person);
  const late = { pct: latePct, terms, today, policyDate, grace, rounding };
  for (const c of claims) {
    if (c.personId !== person.id || !isOpen(c) || !counts(c, held)) continue;
    const due = claimDue(c, gradesOf(person), rates, floor, late) ?? 0n;
    const age = daysBetween(c.date, today);
    if (age <= 30) aged.upTo30 += due;
    else if (age <= 60) aged.upTo60 += due;
    else aged.over60 += due;
  }
  return aged;
}

/** The sheet's age buckets: everyone's added up (not trimmed). */
export function sheetAged(people: Person[], claims: Claim[], rates: Rate[] | undefined, floor: OnDate, terms: number,
                          today: string | undefined, latePct: OnDate, policyDate?: string, grace?: Grace, rounding?: OnDate): Aged {
  return people.reduce<Aged>((s, p) => {
    const a = personAged(p, claims, rates, floor, terms, today, latePct, policyDate, grace, rounding);
    return { upTo30: s.upTo30 + a.upTo30, upTo60: s.upTo60 + a.upTo60, over60: s.over60 + a.over60 };
  }, { upTo30: 0n, upTo60: 0n, over60: 0n });
}

function AgedHead() {
  return (
    <>
      <th>Aged 0–30</th>
      <th>Aged 31–60</th>
      <th>Aged 61+</th>
    </>
  );
}

// A person's due of their OPEN and PENDING claims that count, split by the claim's age on the sheet's today.
function PersonAged({ sheet, personId }: { sheet: string; personId: number }) {
  const fig = useFigures();
  const person = usePeople(sheet).data?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const a = person
    ? personAged(person, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding)
    : { upTo30: 0n, upTo60: 0n, over60: 0n };
  return (
    <>
      <td data-testid="person-aged-0-30">{fig(format(a.upTo30))}</td>
      <td data-testid="person-aged-31-60">{fig(format(a.upTo60))}</td>
      <td data-testid="person-aged-61">{fig(format(a.over60))}</td>
    </>
  );
}

// The sheet's due of OPEN and PENDING claims that count, by age: everyone's buckets added up.
function SheetAged({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const people = usePeople(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const a = sheetAged(people, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding);
  return (
    <p>
      Aged 0–30: <strong data-testid="rollup-aged-0-30">{fig(format(a.upTo30))}</strong>, 31–60:{' '}
      <strong data-testid="rollup-aged-31-60">{fig(format(a.upTo60))}</strong>, 61+:{' '}
      <strong data-testid="rollup-aged-61">{fig(format(a.over60))}</strong>
    </p>
  );
}

export const contributions = [
  HomePage.fill({ order: 31.6, Component: SheetAged }),
  PeopleHead.fill({ order: 17.5, Component: AgedHead }),
  PersonCells.fill({ order: 17.5, Component: PersonAged }),
];
