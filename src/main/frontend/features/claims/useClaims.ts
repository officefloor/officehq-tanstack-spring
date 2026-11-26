import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type ClaimStatus = 'DRAFT' | 'OPEN' | 'SETTLED' | 'VOID';

/** A claim as the store holds it; `amount` always carries two decimals. */
export type ClaimView = {
  id: number;
  personId: number;
  amount: string;
  date: string;
  note: string;
  status: ClaimStatus;
  /** The claim's number on the sheet, given when it is opened; null while a draft or once voided. */
  number: number | null;
  /** The due fixed when the claim was settled; null while its due is live (unsettled, or settled with no rate). */
  settledDue: string | null;
  /** The user who opened the claim; null if it was never opened. */
  openedBy: string | null;
  /** Whether the person's last statement bound the claim, to `statedDue` (null: n/a). */
  stated: boolean;
  statedDue: string | null;
};

/** Only OPEN and SETTLED claims count toward claimed, due-total and every total. */
export function counts(c: ClaimView): boolean {
  return c.status === 'OPEN' || c.status === 'SETTLED';
}

export const claimsKey = (sheetId: string) => ['sheet', sheetId, 'claims'] as const;

// Every claim on the sheet, newest first. Keyed under the sheet, so re-loading the sheet re-reads them.
export const claimsQuery = (sheetId: string) =>
  queryOptions({
    queryKey: claimsKey(sheetId),
    queryFn: () => getJson<ClaimView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/claims`),
  });

export function useClaims(sheetId: string) {
  return useQuery(claimsQuery(sheetId));
}

/** Amounts are added in whole cents, so the sum is exact. */
function cents(amount: string): number {
  const [whole, frac = ''] = amount.split('.');
  return Number(whole) * 100 + Number((frac + '00').slice(0, 2));
}

/** The sum of the amounts of those of these claims that count (OPEN and SETTLED), with two decimals. */
export function claimed(claims: ClaimView[]): string {
  const total = claims.filter(counts).reduce((sum, c) => sum + cents(c.amount), 0);
  return `${Math.floor(total / 100)}.${String(total % 100).padStart(2, '0')}`;
}
