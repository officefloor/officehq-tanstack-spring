import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's patrons; under sheetKey, so a re-load re-reads it. */
export const patronsKey = (sheet: string) => [...sheetKey(sheet), 'patrons'] as const;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const patronPath = (sheet: string, personId: number) => `${sheetPath(sheet)}/people/${personId}/patrons`;

/** Each person's patrons' ids by person id; a person with none is left out. */
export function usePatrons(sheet: string) {
  return useQuery({
    queryKey: patronsKey(sheet),
    queryFn: () => getJson<Record<string, number[]>>(`${sheetPath(sheet)}/patrons`),
  });
}

/** Adds up money figures ("1.25"), skipping "n/a" and blanks, as a figure with two places. */
export function sumMoney(figures: string[]): string {
  let cents = 0n;
  for (const f of figures) {
    const m = /^(-?)(\d+)(?:\.(\d{1,2}))?$/.exec(f.trim());
    if (!m) continue;
    const c = BigInt(m[2]) * 100n + BigInt((m[3] ?? '').padEnd(2, '0'));
    cents += m[1] ? -c : c;
  }
  const neg = cents < 0n;
  const abs = neg ? -cents : cents;
  return `${neg ? '-' : ''}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}
