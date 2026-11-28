import { hundredths } from '../rates/rates';

/**
 * A person's score: their settled figures (two decimals) divided by 100, less 5 for every overdue
 * claim, rounded half to even to a whole number ("-5" when negative, never "-0").
 */
export function scoreOf(settled: string, overdueCount: number): string {
  // in ten-thousandths of a point: settled hundredths / 100 / 100
  const n = hundredths(settled) - 50000n * BigInt(overdueCount);
  const unit = 10000n;
  let q = n / unit; // truncates toward zero
  const r = n - q * unit;
  const twice = 2n * (r < 0n ? -r : r);
  if (twice > unit || (twice === unit && q % 2n !== 0n)) q += n < 0n ? -1n : 1n;
  return q.toString();
}

/**
 * A person's band from their score: HIGH at or above the high threshold, MID at or above the mid
 * one, else LOW; blank while either threshold is blank.
 */
export function bandOf(score: string, mid: number | null | undefined, high: number | null | undefined): string {
  if (mid == null || high == null) return '';
  const n = BigInt(score);
  if (n >= BigInt(high)) return 'HIGH';
  if (n >= BigInt(mid)) return 'MID';
  return 'LOW';
}
