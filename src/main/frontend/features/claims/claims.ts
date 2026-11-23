import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Person } from '../people/people';

/** A claim; `amount` is a decimal string with exactly two decimals, `date` is yyyy-mm-dd. */
export type Claim = { id: number; personId: number; amount: string; date: string; note: string; status: ClaimStatus;
  /** The claim's number on the sheet, given when it is opened and kept if it is voided; null for a draft. */
  number: number | null;
  /** The due fixed when the claim was settled (two decimals); null while its due is live. */
  settledDue: string | null;
  /** The user who opened the claim, kept when it is voided; null for a draft. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim: it then shows and totals `statedDue`. */
  stated: boolean;
  /** The figure the last statement bound the claim to (two decimals); null when it had none. */
  statedDue: string | null };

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

/** Add up two-decimal amounts exactly (in cents) and show the sum with two decimals. */
export function sumAmounts(amounts: string[]): string {
  let cents = 0n;
  for (const a of amounts) {
    const [whole, frac = ''] = a.split('.');
    cents += BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
  }
  const whole = cents / 100n;
  const frac = (cents % 100n).toString().padStart(2, '0');
  return `${whole}.${frac}`;
}
