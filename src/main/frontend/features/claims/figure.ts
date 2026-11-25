import type { Grade } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { hundredths, liveDueOf, rateOn } from '../rates/useRates';
import type { Claim } from './useClaims';

/**
 * The figure (in hundredths) a claim adds to a due-total: its settled figure, else the figure its
 * person's last statement bound it to, else its live due at its person's grade's rate in force on
 * its date, at least the sheet's floor (hundredths). Undefined when it has none.
 */
export function claimFigure(claim: Claim, grade: Grade, rates: Rate[] | undefined, floor: bigint): bigint | undefined {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const pct = rateOn(rates, grade, claim.date);
  return pct === undefined ? undefined : liveDueOf(hundredths(claim.amount), hundredths(pct), floor);
}
