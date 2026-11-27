import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import type { PersonView } from '../people/usePeople';
import { hundredths } from '../rates/useRates';
import { overdueOf, useOverdueInputs } from './overdue.slot';
import { settledOpenOf } from './settledOpen.slot';

/**
 * A person's score: their settled-total divided by 100, minus 5 for every overdue claim of theirs that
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

function ScoreHead() {
  return <th>Score</th>;
}

function PersonScore({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const { claims, rates, today, floor, late } = useOverdueInputs(sheetId);
  const mine = claims.filter((c) => c.personId === person.id);
  const { settled } = settledOpenOf(person, mine, rates, floor, late);
  const { count } = overdueOf(person, mine, rates, today, floor, late);
  return <td data-testid="person-score">{scoreOf(settled, count)}</td>;
}

export const contributions = [
  PersonHead.fill({ order: 27, Component: ScoreHead }),
  PersonCells.fill({ order: 27, Component: PersonScore }),
];
