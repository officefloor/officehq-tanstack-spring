import { useQuery } from '@tanstack/react-query';
import { deleteJson, getJson, postJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';
import { isBound, isCorrection, toCents, formatCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { floorOn, halfUp, lateCents, roundBasis } from '../claims/overdue';
import type { Late } from '../claims/overdue';

/** A grade's rate as the store holds it: `pct` is a percent with two decimals, in force from
 *  `from` (yyyy-MM-dd), or from the beginning of time when `from` is null, through `to` (inclusive),
 *  or with no end when `to` is null. */
export type Rate = {
  grade: string; from: string | null; pct: string; to: string | null; level?: number; version?: number;
  /** For a forward-only rate (saved with a from-date on or after the sheet's today), the highest
   *  claim id when it was saved: it prices only claims added after that (a claim's `seq`). Null or
   *  absent: it prices every claim. */
  after?: number | null;
  /** Its older versions, oldest first: a claim falls back to the newest that applies to it. */
  older?: { version: number; pct: string; to: string | null; after: number | null }[];
};

/** Whether a rate is the sheet's own (not one it falls back to from a parent sheet). */
export const isOwn = (r: Rate) => (r.level ?? 0) === 0;

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const ratesKey = (sheetId: string) => [...sheetKey(sheetId), 'rates'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/rates`;

/** The sheet's own rates (level 0), then those of its parent (level 1), its parent's parent (2)
 *  and so on, that it falls back to; a grade with no rate is absent. */
export function useRates(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: ratesKey(sheetId),
    queryFn: () => getJson<Rate[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Set a grade's rate from a date ('' or null: from the beginning of time) through a date ('' or
 *  null: no end); replaces the grade's rate with the same from-date. */
export function setRate(sheetId: string, grade: string, pct: string, from: string | null, to: string | null, user: string) {
  return putJson<Rate>(`${base(sheetId)}/${encodeURIComponent(grade)}`, { pct, from: from || null, to: to || null }, user);
}

/** A steward withdraws the newest version of a grade's rate from a date (null: from the beginning of
 *  time): the version before it applies again, or the rate is gone when it has none. */
export function withdrawRate(sheetId: string, grade: string, from: string | null, user: string) {
  const q = from ? `?from=${encodeURIComponent(from)}` : '';
  return deleteJson<void>(`${base(sheetId)}/${encodeURIComponent(grade)}${q}`, user);
}

/** Import pasted lines of grade,rate,from,to; the server checks every line first and sets none
 *  when one is refused. Answers how many were set. */
export function importRates(sheetId: string, text: string, user: string) {
  return postJson<{ set: number }>(`${base(sheetId)}/import`, { text }, user);
}

/** A percent as a rate takes it: 0.00 or more, with up to two decimals. */
export const PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** Shown for a due whose grade has no rate. */
export const NA = 'n/a';

/**
 * The rate (percent, two decimals) in force for a grade on a date (yyyy-MM-dd): of the grade's
 * rates from on or before the date, the latest (a rate with no from-date applies from the beginning
 * of time), unless that rate's to-date is before the date. When none of the sheet's own applies,
 * its parent's are taken the same way, then the parent's parent's, and so on. Undefined when none applies.
 */
export function rateFor(rates: Rate[] | undefined, grade: string, date: string): string | undefined {
  const deepest = Math.max(0, ...(rates ?? []).map((r) => r.level ?? 0));
  for (let level = 0; level <= deepest; level++) {
    const pct = rateAt(rates, level, grade, date);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

/** Whether a version saved after the claim `after` (null: for every claim) applies to a claim. */
const appliesTo = (after: number | null | undefined, seq: number | null | undefined) =>
  after == null || seq == null || seq > after;

/** The rates as they apply to a claim (by `seq`, where it stands in the order claims were added):
 *  each rate's newest version that applies to it; a rate none of whose versions does is left out. */
export function ratesFor(rates: Rate[] | undefined, seq: number | null | undefined): Rate[] {
  const out: Rate[] = [];
  for (const r of rates ?? []) {
    if (appliesTo(r.after, seq)) {
      out.push(r);
      continue;
    }
    const v = [...(r.older ?? [])].reverse().find((o) => appliesTo(o.after, seq));
    if (v) out.push({ ...r, pct: v.pct, to: v.to, version: v.version, after: v.after, older: [] });
  }
  return out;
}

/**
 * The rate (percent, two decimals) that prices a claim of a grade: the rate in force on the claim's
 * date (see {@link rateFor}) of the rates that apply to it — a forward-only rate saved after the
 * claim was added is left out, the claim keeping the rates that applied to it. The rates panel,
 * preview and calendar show the rate in force ({@link rateFor}) without regard to this.
 */
export function claimRate(rates: Rate[] | undefined, grade: string, claim: Claim): string | undefined {
  return rateFor(ratesFor(rates, claim.seq), grade, claim.date);
}

function rateAt(rates: Rate[] | undefined, level: number, grade: string, date: string): string | undefined {
  let best: Rate | undefined;
  for (const r of rates ?? []) {
    if ((r.level ?? 0) !== level || r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < date) return undefined;
  return best?.pct;
}

/**
 * An amount's due at a rate, in whole cents: amount x rate / 100, rounded to two decimals half to
 * even (banker's rounding), or half up (away from zero) when {@code up}. Exact: both are held as integers (cents, hundredths of a
 * percent).
 */
export function dueCents(amount: string, pct: string, up = false): number {
  const signed = BigInt(toCents(amount)) * BigInt(toCents(pct));
  const rounded = Number(roundBasis(signed < 0n ? -signed : signed, up));
  return signed < 0n ? -rounded : rounded;
}

/** An amount's due at a grade's rate, with two decimals, or n/a when the grade has no rate. */
export function due(amount: string, pct: string | undefined): string {
  return pct === undefined ? NA : formatCents(dueCents(amount, pct));
}

/** A claim's figure: the figure fixed when it was settled, else the figure its person's latest
 *  statement bound it to (a PENDING claim is not bound), else live at its person's grade rate in force on the claim's date,
 *  rounded half up when dated before the sheet's policy date (a correction: when the claim it
 *  corrects is) and half to even otherwise — the rate figure, before any late charge or floor (two decimals). */
export function claimFigure(claim: Claim, pct: string | undefined, _floor: string, late: Late): string {
  if (claim.settledDue !== null) return claim.settledDue;
  if (isBound(claim)) return claim.statedDue ?? NA;
  if (pct === undefined) return NA;
  return formatCents(dueCents(claim.amount, pct, halfUp(claim, late)));
}

/** A claim's due: the greater of the floor in force on its date and its figure (the floored figure), with the
 *  late charge of an open (OPEN or PENDING), overdue claim worked out on that floored figure on top (two decimals); n/a when its figure is. A settled claim's
 *  figure stays frozen (it already holds the charge and floor); a correction has no floor and no late charge. */
export function claimDue(claim: Claim, pct: string | undefined, floor: string, late: Late): string {
  const figure = claimFigure(claim, pct, floor, late);
  if (figure === NA) return NA;
  const cents = toCents(figure);
  // a settled claim's figure stays frozen; a stated claim's bound due is as shown when it was bound
  if (isCorrection(claim) || claim.settledDue !== null || isBound(claim)) return formatCents(cents);
  // the floor in force on its date is applied first; the late charge is worked out on the floored figure
  const floored = Math.max(cents, toCents(floorOn(late, claim.date, floor)));
  return formatCents(floored + lateCents(claim, floored, late));
}

