import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A duplicate: a person's name, a date (YYYY-MM-DD), an amount (two decimals) and how many of the
 *  person's claims (VOID and DELETED left out) have that date and amount — two or more. */
export type Duplicate = { name: string; date: string; amount: string; count: number };

/**
 * The sheet's duplicate claims: people in list order, then by date, then by amount. Run on
 * demand, so every press re-reads the store.
 */
export function useDuplicates(sheet: string) {
  return useMutation({
    mutationFn: () => getJson<Duplicate[]>(`/api/sheets/${encodeURIComponent(sheet)}/duplicate-claims`),
  });
}
