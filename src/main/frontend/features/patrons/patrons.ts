import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's patrons; under sheetKey, so a re-load re-reads it. */
export const patronsKey = (sheet: string) => [...sheetKey(sheet), 'patrons'] as const;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const patronPath = (sheet: string, personId: number) => `${sheetPath(sheet)}/people/${personId}/patrons`;

/** A patron's id and their share ("33.34", out of 100.00) of the person's backing. */
export type PatronShare = { patronId: number; share: string };

/** Each person's patrons with their shares by person id, in the order named; a person with none is left out. */
export function usePatrons(sheet: string) {
  return useQuery({
    queryKey: patronsKey(sheet),
    queryFn: () => getJson<Record<string, PatronShare[]>>(`${sheetPath(sheet)}/patrons`),
  });
}

/** A two-place figure ("1.25") as hundredths; anything else ("n/a", blank) as null. */
function toCents(f: string): bigint | null {
  const m = /^(-?)(\d+)(?:\.(\d{1,2}))?$/.exec(f.trim());
  if (!m) return null;
  const c = BigInt(m[2]) * 100n + BigInt((m[3] ?? '').padEnd(2, '0'));
  return m[1] ? -c : c;
}

/** Hundredths as a two-place figure. */
function fromCents(cents: bigint): string {
  const neg = cents < 0n;
  const abs = neg ? -cents : cents;
  return `${neg ? '-' : ''}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/**
 * Adds up each figure times its share divided by 100, rounded half to even to two places; figures
 * that are not money ("n/a", blanks) are skipped.
 */
export function sumShared(items: { figure: string; share: string }[]): string {
  // figure (hundredths) x share (hundredths) is in units of 1/10000 of a cent once divided by 100
  let total = 0n;
  for (const { figure, share } of items) {
    const f = toCents(figure);
    const s = toCents(share);
    if (f === null || s === null) continue;
    total += f * s;
  }
  const d = 10000n;
  const neg = total < 0n;
  const abs = neg ? -total : total;
  let q = abs / d;
  const r = abs % d;
  if (r * 2n > d || (r * 2n === d && q % 2n === 1n)) q += 1n;
  return fromCents(neg ? -q : q);
}
