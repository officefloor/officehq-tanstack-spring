import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useClaims, type Claim } from '../claims/claims';
import { usePeople, type Person } from '../people/people';
import { personOverdue } from '../overdue/overdue';
import { useFloor, useLate, useScoreThresholds, useTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/today';
import { type OnDate, type Rate, type Late, useRates } from './rates';
import { personSplit } from './split.slot';

/** Rounds n / d (d > 0) half to even, to a whole number. */
function divHalfEven(n: bigint, d: bigint): bigint {
  const neg = n < 0n;
  const abs = neg ? -n : n;
  let q = abs / d;
  const r = (abs % d) * 2n;
  if (r > d || (r === d && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** A person's score: their settled figures (the due of their counted SETTLED claims that correct nothing, in hundredths) divided by 100,
 *  minus 5 for every overdue claim of theirs that counts, rounded half to even to a whole number. */
export function personScore(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, terms: number,
                            today: string | undefined, late: Late, people?: Person[]): bigint {
  // corrections leave the score: only SETTLED claims that correct nothing count toward its settled figures
  const { settled } = personSplit(person, claims.filter((c) => !c.corrects), rates, floor, late, people);
  const { count } = personOverdue(person, claims, rates, floor, terms, today, late.pct, late.policyDate, late.grace, late.rounding);
  // settled is in hundredths: settled / 100 (as money) / 100 = settled / 10000; the overdue part is whole.
  return divHalfEven(settled, 10000n) - 5n * BigInt(count);
}

function ScoreHead() {
  return <th>Score</th>;
}

// A person's score.
function PersonScore({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet).data;
  const person = people?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const score = person ? personScore(person, claims, rates, floor, terms, today, late, people) : 0n;
  return <td data-testid="person-score">{score.toString()}</td>;
}

/** A score's band against the thresholds: HIGH at or above the high one, MID at or above the mid one, else LOW. */
export function scoreBand(score: bigint, t: { mid: bigint; high: bigint }): string {
  if (score >= t.high) return 'HIGH';
  if (score >= t.mid) return 'MID';
  return 'LOW';
}

function BandHead() {
  return <th>Band</th>;
}

// A person's band: shown only while both score thresholds are set.
function PersonBand({ sheet, personId }: { sheet: string; personId: number }) {
  const people = usePeople(sheet).data;
  const person = people?.find((p) => p.id === personId);
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const terms = useTerms(sheet);
  const today = useSheetToday(sheet);
  const late = useLate(sheet);
  const thresholds = useScoreThresholds(sheet);
  const band = person && thresholds
    ? scoreBand(personScore(person, claims, rates, floor, terms, today, late, people), thresholds) : '';
  return <td data-testid="person-band">{band}</td>;
}

export const contributions = [
  PeopleHead.fill({ order: 17.2, Component: ScoreHead }),
  PersonCells.fill({ order: 17.2, Component: PersonScore }),
  PeopleHead.fill({ order: 17.3, Component: BandHead }),
  PersonCells.fill({ order: 17.3, Component: PersonBand }),
];
