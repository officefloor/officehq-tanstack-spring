import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import type { Person } from '../people/people';
import { roundHalfEven, useFloor, useRateOn } from '../rates/rates';
import { personSplit } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { overdue, useLate } from '../terms/terms';

/** A person's score: their settled figures (hundredths) divided by 100, minus 5 for every overdue
 *  claim of theirs that counts, rounded half to even to a whole number. */
export function personScore(settled: bigint, overdueCount: number): bigint {
  // settled is in hundredths: /100 to units, /100 again = /10000; 5 per overdue = 50000 in those units.
  return roundHalfEven(settled - 50000n * BigInt(overdueCount));
}

function ScoreHead() {
  return <th>Score</th>;
}

function PersonScore({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const { settled } = personSplit(person, claims, rate, floor, late);
  const o = overdue(claims, person, today, rate, floor, late);
  return <td data-testid="person-score">{personScore(settled, o.count).toString()}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 34, Component: ScoreHead }),
  PersonRow.fill({ order: 34, Component: PersonScore }),
];
