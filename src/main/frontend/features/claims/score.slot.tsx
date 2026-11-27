import { useSettings } from '../access/useAccess';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from '../people/usePeople';
import { hundredths } from '../rates/useRates';
import { overdueOf, useOverdueInputs } from './overdue.slot';
import { settledOpenOf } from './settledOpen.slot';

/**
 * A person's score: their settled-total (corrections left out) divided by 100, minus 5 for every overdue claim of theirs that
 * counts, rounded half to even to a whole number. Done in hundredths so it is exact.
 */
export function scoreOf(settled: string, overdueCount: number): string {
  // settled in hundredths; the score is settled / 10000 - 5 * count, i.e. (settled - 50000 * count) / 10000.
  const n = hundredths(settled) - 50000n * BigInt(overdueCount);
  const d = 10000n;
  const abs = n < 0n ? -n : n;
  let q = abs / d;
  const r = abs % d;
  if (r * 2n > d || (r * 2n === d && q % 2n === 1n)) q += 1n;
  const value = n < 0n ? -q : q;
  return String(value);
}

/** A person's band for a score: HIGH at or above the high threshold, MID at or above the mid one, else LOW; '' while either is blank. */
export function bandOf(score: string, mid: number | null | undefined, high: number | null | undefined): string {
  if (mid == null || high == null) return '';
  const n = Number(score);
  if (n >= high) return 'HIGH';
  if (n >= mid) return 'MID';
  return 'LOW';
}

function ScoreHead() {
  return <th>Score</th>;
}

function BandHead() {
  return <th>Band</th>;
}

/** The person's score as shown. */
function usePersonScore(sheetId: string, person: PersonView): string {
  const { claims, rates, today, floor, late } = useOverdueInputs(sheetId);
  const mine = claims.filter((c) => c.personId === person.id);
  // Only SETTLED claims that correct nothing count toward the score's settled figures.
  const { settled } = settledOpenOf(person, mine.filter((c) => c.corrects == null), rates, floor, late);
  const { count } = overdueOf(person, mine, rates, today, floor, late);
  return scoreOf(settled, count);
}

function PersonScore({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  return <td data-testid="person-score">{usePersonScore(sheetId, person)}</td>;
}

function PersonBand({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const score = usePersonScore(sheetId, person);
  const settings = useSettings(sheetId).data;
  return <td data-testid="person-band">{bandOf(score, settings?.scoreMid, settings?.scoreHigh)}</td>;
}

export const contributions = [
  PersonHead.fill({ order: 27, Component: ScoreHead }),
  PersonCells.fill({ order: 27, Component: PersonScore }),
  PersonHead.fill({ order: 28, Component: BandHead }),
  PersonCells.fill({ order: 28, Component: PersonBand }),
];
