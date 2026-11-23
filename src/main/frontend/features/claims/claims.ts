import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Person } from '../people/people';
import { hundredths, showHundredths } from '../rates/rates';

/** A claim; `amount` is a decimal string with exactly two decimals, `date` is yyyy-mm-dd. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus;
  /** The claim's number, given when it is opened and kept if it is voided; null for a draft: a
   *  sheet-wide number ("1") or, under period numbering, one within its period ("P1-1", "X-1"). */
  number: string | null;
  /** The due fixed when the claim was settled (two decimals); null while its due is live. */
  settledDue: string | null;
  /** The user who opened the claim, kept when it is voided; null for a draft. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim: it then shows and totals `statedDue`. */
  stated: boolean;
  /** The figure the last statement bound the claim to (two decimals); null when it had none. */
  statedDue: string | null;
  /** For a correction (a negative amount), the number of the settled claim it corrects; else null. */
  corrects: string | null };

/** A claim's status: DRAFT → OPEN → SETTLED; DRAFT or OPEN → VOID. */
export type ClaimStatus = 'DRAFT' | 'OPEN' | 'SETTLED' | 'VOID';

/** Whether a claim counts toward claimed, due and every total: only OPEN and SETTLED do. */
export const counts = (c: Claim): boolean => c.status === 'OPEN' || c.status === 'SETTLED';

/** Whether a claim counts toward its person's live totals (and the sheet's and a period's): as
 *  {@link counts}, except that a held person's OPEN claims do not. */
export const countsFor = (c: Claim, person: Person | undefined): boolean =>
  counts(c) && !(person?.held && c.status === 'OPEN');

/** The query key for the sheet's claims; loading the sheet resets everything under ['sheet', id]. */
export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

/** Every claim on the sheet, newest first. */
export function useClaims(sheetId: string) {
  return useQuery({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<Claim[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });
}

/** An amount as entered: 0 or more, with up to two decimals. */
export const AMOUNT = /^\d+(\.\d{1,2})?$/;

/** A claim's amount as entered on the claim form, with up to two decimals; a negative amount is a
 *  correction. */
export const CLAIM_AMOUNT = /^-?\d+(\.\d{1,2})?$/;

/** A claim number as entered for the claim a correction corrects: blank, a whole number, or a
 *  period number (a period's name or X, a dash, and a whole number). */
export const CLAIM_NUMBER = /^(\d+|\S+-\d+)?$/;

/** Add up two-decimal amounts exactly (in cents) and show the sum with two decimals. */
export function sumAmounts(amounts: string[]): string {
  return showHundredths(amounts.reduce((acc, a) => acc + hundredths(a), 0n));
}
