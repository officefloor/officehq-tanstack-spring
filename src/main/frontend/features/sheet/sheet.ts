import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';
import { usePools } from '../pools/pools';
import type { PoolRow } from '../pools/pools';

/** One recorded value of a dated setting: in force from its from-date (yyyy-mm-dd); null: none. */
export type Dated = { from: string; value: string | null };

/**
 * The sheet: its today, and the value in force on its today of each dated setting — its clerk limit
 * (two decimals; null: no limit), its floor (two decimals), its terms (days), its late percent (two
 * decimals), each grade's own terms (null: the sheet's terms) and its cap — with its policy date (null:
 * the sheet's today); and every dated value recorded, by key (floor, late-pct, terms, ...), in from-date order.
 */
export type SheetInfo = { id: string; today: string; clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null; periodNumberingFrom: string | null; gradeTerms: Record<string, number | null>; gradeGrace?: Record<string, number | null>; cap: string | null; proofThreshold?: string | null; gradeProofThreshold?: Record<string, string | null>; gradeClerkLimit?: Record<string, string | null>; noteThreshold?: string | null; reviewThreshold?: string | null; perms?: Record<string, string>; graceDays?: number | null; escalateAfter?: number | null; reviewSla?: number | null; pendingSla?: number | null; entryDate?: string | null; dated?: Record<string, Dated[]>; archived?: boolean; lastSettleBatch?: number | null; pot?: string | null; parent?: string | null; fiscalStartMonth?: number; alertThreshold?: string | null; proofKinds?: string | null; rounding?: string | null; defaultGrade?: string | null; scoreMid?: number | null; scoreHigh?: number | null; scoreLog?: string | null; maxOpen?: number | null; policyVersions?: (string | null)[]; policyVersion?: number };

/** The sheet's starting floor and late percent: in force before every from-date recorded. */
export const START_FLOOR = '1.00';
export const START_LATE_PCT = '0.00';

/** A dated setting's value in force on a date: the latest from-date on or before it; else `start`. */
export function datedOn(entries: Dated[] | undefined, date: string, start: string): string {
  let value: string | null = null;
  for (const e of entries ?? []) {
    if (e.from > date) break;
    value = e.value;
  }
  return value == null || value === '' ? start : value;
}

/**
 * The policy version in force on a date: how many of the sheet's policy versions (their from-dates, in
 * version order) have a from-date on or before it; one with no from-date counts always.
 */
export function policyVersionOn(froms: (string | null)[] | undefined, date: string): number {
  return (froms ?? []).filter((f) => f == null || f <= date).length;
}

/**
 * A person's cap: the one in force on the date of their latest claim that counts (`dates`: those
 * claims' dates; none: the sheet's today); null: no cap.
 */
export function capOn(late: Late, dates: string[]): string | null {
  if (!late.caps) return late.cap ?? null;
  const latest = dates.reduce((m, d) => (d > m ? d : m), '') || late.today;
  const v = datedOn(late.caps, latest, '');
  return v === '' ? null : v;
}

/** The fiscal year (FY<yyyy>, by the calendar year its first day falls in) a date falls in, given the start month (1 to 12). */
export function fiscalYearOf(date: string, startMonth: number): string {
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}

export const sheetInfoKey = (sheet: string) => ['sheet', sheet, 'info'] as const;

/**
 * The active sheet as the store holds it, including its today. Any feature that needs a date
 * (a default date, a date-dependent decision) reads the sheet's today from here, never the real
 * clock. Kept under ['sheet', id] so loading the sheet re-reads it.
 */
export function useSheetInfo() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: sheetInfoKey(sheet),
    queryFn: () => getJson<SheetInfo>(`/api/sheets/${encodeURIComponent(sheet)}`),
    enabled: sheet !== '',
  });
}

/** The active sheet's floor (two decimals): a claim's live due is at least it; '' until read. */
export function useSheetFloor(): string {
  return useSheetInfo().data?.floor ?? '';
}

/** The active sheet's today (yyyy-mm-dd), or '' until it has been read. */
export function useSheetToday(): string {
  return useSheetInfo().data?.today ?? '';
}

/** The active sheet's terms in days (a claim's due-by is its date plus them), or undefined until read. */
export function useSheetTerms(): number | undefined {
  return useSheetInfo().data?.terms;
}

/**
 * What a late charge (and a claim's rounding) needs: the sheet's late percent (two decimals), its
 * terms (days), its today and its policy date in force (yyyy-mm-dd; the sheet's today when none is
 * set) — a claim rounding by a date before it rounds half up, else half to even — and the sheet's cap
 * (two decimals; null: none): a person's due-total plus their cut total is at most it — their due-total
 * is at most the cap less their cut total (not below 0.00). Cuts: each person's cut total (two decimals)
 * by person id, as the pools show it (none: no cuts).
 */
export type Late = { pct: string; terms: number; today: string; policy: string; cap?: string | null; cuts?: Record<number, string>; floors?: Dated[]; pcts?: Dated[]; graces?: Record<string, Dated[]>; roundings?: Dated[]; caps?: Dated[] };

/**
 * The grace days (setting grace-<grade>, dated) in force on a claim's date for the grade its person had
 * on that date: an overdue claim counts from its due-by plus them; 0 when none.
 */
export function graceOn(late: Late | undefined, grade: string | undefined, date: string): number {
  if (!late?.graces || !grade) return 0;
  const v = datedOn(late.graces[grade], date, '');
  return v === '' ? 0 : Number(v);
}

/** The late charge settings of a sheet as read: the dated floor and late percent go with them. */
export function lateOf(data: SheetInfo): Late {
  return {
    pct: data.latePct, terms: data.terms, today: data.today, policy: data.policyDate ?? data.today, cap: data.cap,
    floors: data.dated?.floor ?? [], caps: data.dated?.cap ?? [], pcts: data.dated?.['late-pct'] ?? [], roundings: data.dated?.rounding ?? [],
    graces: Object.fromEntries(
      Object.entries(data.dated ?? {}).filter(([k]) => /^grace-[ABC]$/.test(k)).map(([k, v]) => [k.slice('grace-'.length), v]),
    ),
  };
}

/** Each person's cut total from the pools as read: their cuts across every pool, added up (two decimals). */
export function cutTotalsOf(pools: PoolRow[]): Record<number, string> {
  const cents: Record<number, bigint> = {};
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.personId == null || m.cut == null) continue;
      const [whole, frac = ''] = m.cut.replace('-', '').split('.');
      const c = BigInt(whole) * 100n + BigInt((frac + '00').slice(0, 2));
      cents[m.personId] = (cents[m.personId] ?? 0n) + (m.cut.startsWith('-') ? -c : c);
    }
  }
  const out: Record<number, string> = {};
  for (const [id, c] of Object.entries(cents)) {
    const size = c < 0n ? -c : c;
    out[Number(id)] = `${c < 0n ? '-' : ''}${size / 100n}.${(size % 100n).toString().padStart(2, '0')}`;
  }
  return out;
}

/** The active sheet's late charge settings, with each person's cut total, or undefined until read. */
export function useSheetLate(): Late | undefined {
  const data = useSheetInfo().data;
  const pools = usePools();
  if (!data) return undefined;
  if (pools.isPending && (data.dated?.cap ?? []).length > 0) return undefined;
  return { ...lateOf(data), cuts: pools.isSuccess ? cutTotalsOf(pools.data) : {} };
}
