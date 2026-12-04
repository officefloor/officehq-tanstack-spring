import { useSplitTotals } from '../rates/rates.slot';
import { useOverdue } from '../overdue/overdue.slot';
import { useSettings } from '../access/useAccess';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';

/** Divides n by d (d > 0), rounding half to even. */
function divHalfEven(n: bigint, d: bigint): bigint {
  let q = n / d;
  let r = n % d;
  if (r < 0n) {
    q -= 1n;
    r += d;
  }
  // now n = q*d + r, 0 <= r < d
  const twice = 2n * r;
  if (twice > d || (twice === d && q % 2n !== 0n)) q += 1n;
  return q;
}

/**
 * A person's score: their settled-total (leaving out corrections) divided by 100, minus 5 for every overdue claim of theirs
 * that counts, rounded half to even to a whole number. Figures are in hundredths.
 */
export function useScore(sheetId: string): (personId: number) => bigint {
  const splitOf = useSplitTotals(sheetId);
  const overdueOf = useOverdue(sheetId);
  return (personId) => {
    const { scoreSettled: settled } = splitOf(personId);
    const { count } = overdueOf(personId);
    // settled is in hundredths: settled/100/100 - 5*count = (settled - 50000*count) / 10000
    return divHalfEven(settled - 50000n * BigInt(count), 10000n);
  };
}

function ScoreHead() {
  return <th>Score</th>;
}

function PersonScore({ sheetId, personId }: { sheetId: string; personId: number }) {
  const score = useScore(sheetId)(personId);
  return <td data-testid="person-score">{score.toString()}</td>;
}

/** The band of a score: HIGH at or above the high threshold, MID at or above the mid one, else
 *  LOW; '' while either threshold is blank. */
export function bandOf(score: bigint, mid: number | null | undefined, high: number | null | undefined): string {
  if (mid == null || high == null) return '';
  if (score >= BigInt(high)) return 'HIGH';
  if (score >= BigInt(mid)) return 'MID';
  return 'LOW';
}

function BandHead() {
  return <th>Band</th>;
}

function PersonBand({ sheetId, personId }: { sheetId: string; personId: number }) {
  const score = useScore(sheetId)(personId);
  const settings = useSettings(sheetId).data;
  return <td data-testid="person-band">{bandOf(score, settings?.scoreMid, settings?.scoreHigh)}</td>;
}

export const contributions = [
  PersonHead.fill({ order: 16.5, Component: ScoreHead }),
  PersonRow.fill({ order: 16.5, Component: PersonScore }),
  PersonHead.fill({ order: 16.6, Component: BandHead }),
  PersonRow.fill({ order: 16.6, Component: PersonBand }),
];
