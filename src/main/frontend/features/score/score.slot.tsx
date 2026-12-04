import { useSplitTotals } from '../rates/rates.slot';
import { useOverdue } from '../overdue/overdue.slot';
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
 * A person's score: their settled-total divided by 100, minus 5 for every overdue claim of theirs
 * that counts, rounded half to even to a whole number. Figures are in hundredths.
 */
export function useScore(sheetId: string): (personId: number) => bigint {
  const splitOf = useSplitTotals(sheetId);
  const overdueOf = useOverdue(sheetId);
  return (personId) => {
    const { settled } = splitOf(personId);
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

export const contributions = [
  PersonHead.fill({ order: 16.5, Component: ScoreHead }),
  PersonRow.fill({ order: 16.5, Component: PersonScore }),
];
