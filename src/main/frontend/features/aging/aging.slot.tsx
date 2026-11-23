import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { countsFor, isOpen, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { countingFigure, showHundredths, useFloor, useRateOn } from '../rates/rates';
import type { FloorOn, RateOn } from '../rates/rates';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';

/** A person's due split by the age of the claim on the sheet's today. */
export type Aged = { upTo30: bigint; upTo60: bigint; over60: bigint };

const DAY_MS = 24 * 60 * 60 * 1000;

/** Whole days from one yyyy-mm-dd to another (negative when `to` is before `from`). */
export function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / DAY_MS);
}

/** The due of a person's open (OPEN or PENDING) claims that count, split by each claim's age on
 *  the sheet's today (the days from its date): 0 to 30, 31 to 60, and 61 or more. A claim dated
 *  after today is 0 to 30; a claim with no figure adds nothing. */
export function personAged(person: Person, claims: Claim[], rate: RateOn, today: string, floor: FloorOn,
  late: Late): Aged {
  const aged: Aged = { upTo30: 0n, upTo60: 0n, over60: 0n };
  for (const c of claims) {
    if (c.personId !== person.id || !isOpen(c) || !countsFor(c, person)) continue;
    const figure = withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor);
    if (figure === null) continue;
    const age = today ? daysBetween(c.date, today) : 0;
    if (age <= 30) aged.upTo30 += figure;
    else if (age <= 60) aged.upTo60 += figure;
    else aged.over60 += figure;
  }
  return aged;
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

function PersonAged({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const aged = personAged(person, claims.data ?? [], rate, today, floor, late);
  return (
    <>
      <td data-testid="person-aged-0-30">{showHundredths(aged.upTo30)}</td>
      <td data-testid="person-aged-31-60">{showHundredths(aged.upTo60)}</td>
      <td data-testid="person-aged-61">{showHundredths(aged.over60)}</td>
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 34, Component: AgedHead }),
  PersonRow.fill({ order: 34, Component: PersonAged }),
];
