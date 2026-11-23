import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import type { Person } from '../people/people';
import { usePeople } from '../people/people';
import { roundHalfEven, useFloor, useRateOn } from '../rates/rates';
import { personSplit } from '../rates/rates.slot';
import { useSheetToday } from '../sheet/sheetToday';
import { overdue, useLate } from '../terms/terms';
import { useSettings } from '../roles/roles';

/** A person's score: their settled figures (hundredths) — SETTLED claims that
 *  correct nothing — divided by 100, minus 5 for every overdue
 *  claim of theirs that counts, rounded half to even to a whole number. */
export function personScore(settled: bigint, overdueCount: number): bigint {
  // settled is in hundredths: /100 to units, /100 again = /10000; 5 per overdue = 50000 in those units.
  return roundHalfEven(settled - 50000n * BigInt(overdueCount));
}

/** A person's band while both thresholds are set: HIGH at or above the high one, MID at or above
 *  the mid one, else LOW; blank while either threshold is blank. */
export function scoreBand(score: bigint, mid: number | null | undefined, high: number | null | undefined): string {
  if (mid === null || mid === undefined || high === null || high === undefined) return '';
  if (score >= BigInt(high)) return 'HIGH';
  if (score >= BigInt(mid)) return 'MID';
  return 'LOW';
}

function ScoreHead() {
  return (
    <>
      <th>Score</th>
      <th>Band</th>
    </>
  );
}

function PersonScore({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const people = usePeople(sheetId).data ?? [];
  const { scoreSettled: settled } = personSplit(person, claims, rate, floor, late, people);
  const o = overdue(claims, person, today, rate, floor, late);
  const settings = useSettings(sheetId).data;
  const score = personScore(settled, o.count);
  return (
    <>
      <td data-testid="person-score">{score.toString()}</td>
      <td data-testid="person-band">{scoreBand(score, settings?.scoreMid, settings?.scoreHigh)}</td>
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 34, Component: ScoreHead }),
  PersonRow.fill({ order: 34, Component: PersonScore }),
];
