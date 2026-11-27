import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { gradeOn, holdsOf, type Grade, type PersonView } from '../people/usePeople';
import { counts, isBound, type ClaimView } from '../claims/useClaims';
import { settingOn, useSettings, type DatedValue, type SettingsView } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { isOverdue, overdueFrom } from '../claims/overdue';
import type { PoolView } from '../pools/usePools';

/**
 * A grade's rate as the store holds it: a percent that always carries two decimals, in force from
 * its from-date (YYYY-MM-DD), or from the beginning of time when from is null, through its to-date
 * when it has one. `level` is 0 (or missing) for the sheet's own rate, 1 for its parent sheet's, 2 for
 * the parent's parent's, 3 for the next one up; past those, for a cloned sheet, the sheet it was
 * cloned from, its parents and its own source, and so on (the server lists them in fallback order).
 */
/** forwardAfter: a forward-only rate's stamp (null or absent: it applies to every claim); it applies only
 *  to claims whose addedSeq is greater. older: the rate's older versions, newest first. */
export type RateView = {
  grade: Grade;
  from: string | null;
  to: string | null;
  pct: string;
  level?: number;
  version?: number;
  forwardAfter?: number | null;
  older?: { pct: string; to: string | null; forwardAfter: number | null }[];
};

/** The sheet's own rates, leaving out those of its ancestors. */
export const ownRates = (rates: RateView[] | undefined): RateView[] => (rates ?? []).filter((r) => !r.level);

export const ratesKey = (sheetId: string) => ['sheet', sheetId, 'rates'] as const;

// The sheet's rates; a grade without one is not listed. Keyed under the sheet, so re-loading the
// sheet re-reads them.
export const ratesQuery = (sheetId: string) => ({
  queryKey: ratesKey(sheetId),
  queryFn: () => getJson<RateView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`),
});

export function useRates(sheetId: string) {
  return useQuery(ratesQuery(sheetId));
}

/**
 * The grade's rate in force on the date: the one whose from-date is the latest on or before it (a
 * rate with no from-date applies from the beginning of time); undefined when none applies, or when
 * that rate's to-date is before the date. When the sheet has none in force then, its parent sheet's
 * rate for the grade and date is used, then the parent's parent's, up to three levels up, then (for a
 * cloned sheet) the rates of the sheet it was cloned from, its parents and source, and so on.
 */
export function rateOn(rates: RateView[] | undefined, grade: Grade, date: string): string | undefined {
  const levels = [...new Set((rates ?? []).map((r) => r.level ?? 0))].sort((a, b) => a - b);
  for (const level of levels) {
    const pct = rateOnLevel(rates ?? [], level, grade, date);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

function rateOnLevel(rates: RateView[], level: number, grade: Grade, date: string): string | undefined {
  let best: RateView | undefined;
  for (const r of rates) {
    if ((r.level ?? 0) !== level || r.grade !== grade || (r.from !== null && r.from > date)) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) best = r;
  }
  if (best?.to != null && best.to < date) return undefined;
  return best?.pct;
}

/**
 * The rate a claim is worked out at: as {@link rateOn}, but a forward-only rate (version) applies only to
 * claims added after it was saved (addedSeq greater than its stamp); a claim added before it keeps the
 * rate's newest older version that applies to it, else the grade's next earlier-dated rate.
 */
export function rateForClaim(rates: RateView[] | undefined, grade: Grade, date: string, addedSeq: number | undefined): string | undefined {
  const levels = [...new Set((rates ?? []).map((r) => r.level ?? 0))].sort((a, b) => a - b);
  for (const level of levels) {
    const pct = claimRateOnLevel(rates ?? [], level, grade, date, addedSeq ?? 0);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

function claimRateOnLevel(rates: RateView[], level: number, grade: Grade, date: string, addedSeq: number): string | undefined {
  const applies = (forwardAfter: number | null | undefined) => forwardAfter == null || addedSeq > forwardAfter;
  const dated = rates
    .filter((r) => (r.level ?? 0) === level && r.grade === grade && (r.from === null || r.from <= date))
    .sort((a, b) => ((b.from ?? '') < (a.from ?? '') ? -1 : (b.from ?? '') > (a.from ?? '') ? 1 : 0));
  for (const r of dated) {
    const v = applies(r.forwardAfter) ? { pct: r.pct, to: r.to } : (r.older ?? []).find((o) => applies(o.forwardAfter));
    if (v === undefined) continue;
    if (v.to != null && v.to < date) return undefined;
    return v.pct;
  }
  return undefined;
}

/** A two-decimal string (negative for a correction) as a whole number of hundredths, exactly. */
export function hundredths(value: string): bigint {
  const negative = value.trim().startsWith('-');
  const [whole, frac = ''] = value.trim().replace(/^[-+]/, '').split('.');
  const abs = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -abs : abs;
}

/** Hundredths as a two-decimal string, with a leading minus when negative. */
export function format(cents: bigint): string {
  const abs = cents < 0n ? -cents : cents;
  return `${cents < 0n ? '-' : ''}${abs / 100n}.${String(abs % 100n).padStart(2, '0')}`;
}

/**
 * An amount times a percent rate, divided by 100, rounded to two decimals — half to even, or half up
 * when `halfUp`; 'n/a' when there is no rate. Done in whole hundredths so the result is exact; a
 * negative amount (a correction) rounds like its positive, with the sign kept.
 */
export function due(amount: string, pct: string | undefined, halfUp = false): string {
  if (pct === undefined) return 'n/a';
  // amount cents x rate hundredths-of-a-percent = due in 1/10000 of a cent.
  const signed = hundredths(amount) * hundredths(pct);
  const exact = signed < 0n ? -signed : signed;
  let cents = exact / 10000n;
  const rest = exact % 10000n;
  if (rest > 5000n || (rest === 5000n && (halfUp || cents % 2n === 1n))) cents += 1n;
  return format(signed < 0n ? -cents : cents);
}

/** A claim with a negative amount is a correction: no floor and no late charge. */
export function isCorrection(c: ClaimView): boolean {
  return hundredths(c.amount) < 0n;
}

/** Two-decimal values added up exactly, skipping 'n/a'. */
export function sumSkippingNa(values: string[]): string {
  return format(values.filter((v) => v !== 'n/a').reduce((s, v) => s + hundredths(v), 0n));
}

/**
 * A sheet's due-total or overdue-total: the figures added up, skipping n/a, leaving out the single
 * highest and the single lowest when there are three or more figures.
 */
export function sumTrimmed(values: string[]): string {
  const figures = values.filter((v) => v !== 'n/a').map(hundredths).sort((a, b) => (a < b ? -1 : a > b ? 1 : 0));
  const kept = figures.length >= 3 ? figures.slice(1, -1) : figures;
  return format(kept.reduce((s, v) => s + v, 0n));
}

/** The due raised to the floor when below it; 'n/a' stays 'n/a', and no floor (undefined) leaves it. */
export function atLeast(value: string, floor: string | undefined): string {
  if (value === 'n/a' || floor === undefined) return value;
  return hundredths(value) < hundredths(floor) ? format(hundredths(floor)) : value;
}

/** What a claim's figure depends on beyond its rate: the sheet's late percent in force on its today; its today;
 *  its policy date in force (the sheet's today when none is set), which decides how a claim rounds; and the
 *  dated settings recorded, from which a claim takes the floor and the late percent in force on its date. */
export type Late = { pct: string; today: string; policyDate: string; history: DatedValue[] };

/** The late charge inputs of these settings on this today; undefined while either loads. */
export function lateOf(settings: SettingsView | undefined, today: string): Late | undefined {
  if (settings === undefined || today === '') return undefined;
  return { pct: settings.latePct ?? '0.00', today, policyDate: settings.policyDate || today, history: settings.history ?? [] };
}

/** The sheet's late charge inputs; undefined while they load. */
export function useLate(sheetId: string): Late | undefined {
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId);
  return lateOf(settings, today);
}

/** The late percent in force on the claim's date (the sheet's starting 0.00 before any is recorded). */
function latePctOn(late: Late, date: string): string {
  return settingOn(late.history, 'late-pct', date, '0.00') ?? '0.00';
}

/** The floor in force on the claim's date (the sheet's starting 1.00 before any is recorded); without
 *  the settings loaded, the floor given. */
function floorOn(late: Late | undefined, date: string, floor: string | undefined): string | undefined {
  return late === undefined ? floor : (settingOn(late.history, 'floor', date, '1.00') ?? undefined);
}

/** A claim rounds by the sheet's rounding mode in force on the date it rounds by when one is; else half up when
 *  that date is before the sheet's policy date, else half to even. */
export function roundsHalfUp(c: ClaimView, late: Late | undefined): boolean {
  if (late === undefined) return false;
  const date = c.roundsBy ?? c.date;
  const mode = settingOn(late.history, 'rounding', date, null);
  if (mode === 'half-up' || mode === 'half-even') return mode === 'half-up';
  return date < late.policyDate;
}

/** Whole days from one date (YYYY-MM-DD) to another. */
export function daysBetween(from: string, to: string): number {
  const ms = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((ms(to) - ms(from)) / 86_400_000);
}

/**
 * An overdue claim's late charge on its figure: for each full 30 days it is overdue, the late percent in force on that
 * boundary date (its due-by plus its grace days, plus 30, 60, 90 ... days) of the figure plus the charges of the boundaries before it (compounding), rounded like the claim's due, the charges added up;
 * a boundary whose percent is 0.00 adds nothing. Undefined when there is none, as for a correction.
 */
export function lateCharge(c: ClaimView, figure: string, late: Late | undefined, grade?: Grade): string | undefined {
  // A waived claim bears no late charge, whatever its overdue state.
  if (figure === 'n/a' || late === undefined || isCorrection(c) || c.waived || !isOverdue(c, late.today, grade, late.history)) {
    return undefined;
  }
  const from = overdueFrom(c, grade, late.history);
  const periods = Math.floor(daysBetween(from, late.today) / 30);
  const charges: string[] = [];
  for (let k = 1; k <= periods; k++) {
    const pct = latePctOn(late, addDays(from, 30 * k));
    if (hundredths(pct) === 0n) continue;
    // Compounding: each boundary charges on the figure plus the charges of the boundaries before it.
    const base = charges.length === 0 ? figure : sumSkippingNa([figure, ...charges]);
    charges.push(due(base, pct, roundsHalfUp(c, late)));
  }
  return charges.length === 0 ? undefined : sumSkippingNa(charges);
}

/** The date (YYYY-MM-DD) the given number of days after another. */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/**
 * A claim's due: the one fixed when it was settled (any late charge frozen in), or else the due its person's last
 * statement bound it to as it showed then, late charge and floor included (a PENDING claim too), or else the greater
 * of the floor in force on its date and its amount at the rate in force on its date for the grade its person had on
 * that date, plus the late charge on that floored figure as the sheet's today makes it.
 * A correction (a negative amount) has neither floor nor late charge.
 */
export function claimDue(
  c: ClaimView,
  rates: RateView[] | undefined,
  grade: Grade,
  floor: string | undefined,
  late?: Late,
): string {
  if (c.settledDue !== null) return c.settledDue;
  // A statement binds the due as shown then: its late charge no longer follows the sheet's today.
  if (isBound(c)) return c.statedDue ?? 'n/a';
  const rated = due(c.amount, rateForClaim(rates, grade, c.date, c.addedSeq), roundsHalfUp(c, late));
  // The floor is applied first, to the rate figure; the late charge is worked out on the floored figure.
  const figure = isCorrection(c) ? rated : atLeast(rated, floorOn(late, c.date, floor));
  const charge = lateCharge(c, figure, late, grade);
  return charge === undefined ? figure : sumSkippingNa([figure, charge]);
}

/** What a shared claim's parts are worked out from: every claim and every person on the sheet. */
/** The sheet's claims and people (for shared claims), and its pools (for each person's cut total, which the cap covers). */
export type Sharing = { claims: ClaimView[]; people: PersonView[]; pools?: PoolView[] };

/** A person's cut total in cents: their cuts across every pool they are a member of (a pool showing no cuts adds nothing). */
export function personCutCents(pools: PoolView[] | undefined, personId: number): bigint {
  let total = 0n;
  for (const p of pools ?? []) {
    for (const m of p.members) {
      if (m.personId === personId && m.cut !== null) total += hundredths(m.cut);
    }
  }
  return total;
}

/** The cap a person's due-total is held to: the sheet's cap less their cut total, not below 0.00 (no cap: none). */
function capFor(person: PersonView, cap: string | null | undefined, sharing?: Sharing): string | null | undefined {
  if (cap == null || cap === '') return cap;
  const left = hundredths(cap) - personCutCents(sharing?.pools, person.id);
  return format(left < 0n ? 0n : left);
}

/**
 * A holder's part of an unsettled shared claim: its amount times their share divided by 100, times the
 * rate of their grade divided by 100, rounded to two decimals like the claim. Exact, in whole units.
 */
export function holderPart(amount: string, share: string, pct: string, halfUp = false): string {
  // amount cents x share hundredths x rate hundredths = the part in 1/100000000 of a cent.
  const signed = hundredths(amount) * hundredths(share) * hundredths(pct);
  const exact = signed < 0n ? -signed : signed;
  let cents = exact / 100000000n;
  const rest = exact % 100000000n;
  if (rest > 50000000n || (rest === 50000000n && (halfUp || cents % 2n === 1n))) cents += 1n;
  return format(signed < 0n ? -cents : cents);
}

/** One part of a shared claim a person holds: the claim and the part (two decimals). */
export type HeldPart = { claim: ClaimView; part: string };

/**
 * The parts of the sheet's shared claims that count (by the rules for the claim's own person): each
 * holder's part is the claim's amount times their share divided by 100, times the rate of the holder's
 * own grade in force on the claim's date divided by 100, rounded like the claim (0.00 when their grade
 * has no rate); a settled claim keeps its parts as frozen (its settled due times the share divided by
 * 100); a claim with no due (n/a) gives none. `given`: by claim id, the parts its holders hold, in hundredths (taken out of
 * its own person's figures); `held`: by holder's person id, the parts they hold.
 */
export function sharedParts(
  sharing: Sharing | undefined,
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
): { given: Map<number, bigint>; held: Map<number, HeldPart[]> } {
  const given = new Map<number, bigint>();
  const held = new Map<number, HeldPart[]>();
  if (!sharing) return { given, held };
  const byId = new Map(sharing.people.map((p) => [p.id, p]));
  const holds = holdsOf(sharing.people);
  for (const c of sharing.claims) {
    if (!c.shares?.length) continue;
    const owner = byId.get(c.personId);
    if (!owner || !counts(c, holds)) continue;
    const claimDueNow = claimDue(c, rates, gradeOn(owner, c.date), floor, late);
    if (claimDueNow === 'n/a') continue;
    for (const s of c.shares) {
      const holder = byId.get(s.personId);
      if (!holder) continue;
      let part: string;
      if (c.settledDue !== null) {
        // A settled claim keeps its parts as frozen: its settled due times the share divided by 100.
        part = due(claimDueNow, s.share);
      } else {
        const pct = rateForClaim(rates, gradeOn(holder, c.date), c.date, c.addedSeq);
        // The holder's grade has no rate: their part is 0.00, and nothing is taken out.
        if (pct === undefined) continue;
        part = holderPart(c.amount, s.share, pct, roundsHalfUp(c, late));
      }
      given.set(c.id, (given.get(c.id) ?? 0n) + hundredths(part));
      held.set(s.personId, [...(held.get(s.personId) ?? []), { claim: c, part }]);
    }
  }
  return { given, held };
}

/**
 * A person's figures, one per claim that counts for them: each of their own counting claims' due less
 * the parts its holders hold, then each part they hold of a claim shared with them (see sharedParts;
 * none without `sharing`).
 */
export function personFigures(
  person: PersonView,
  mine: ClaimView[],
  rates: RateView[] | undefined,
  floor: string | undefined,
  late: Late | undefined,
  sharing?: Sharing,
): { claim: ClaimView; due: string; held: boolean }[] {
  const holds = holdsOf([person]);
  const parts = sharedParts(sharing, rates, floor, late);
  const own = mine.filter((c) => counts(c, holds)).map((c) => {
    const d = claimDue(c, rates, gradeOn(person, c.date), floor, late);
    const given = parts.given.get(c.id);
    return { claim: c, due: d === 'n/a' || given === undefined ? d : format(hundredths(d) - given), held: false };
  });
  const theirs = (parts.held.get(person.id) ?? []).map((h) => ({ claim: h.claim, due: h.part, held: true }));
  return [...own, ...theirs];
}

/**
 * A person's due-total: the sum of their figures (see personFigures; each already rounded:
 * a settled claim's frozen due, a stated claim's bound figure, or else its live due). 'n/a' when their
 * grade in force on the sheet's today has no rate in force then, unless a counting claim keeps a fixed
 * figure or has a figure and is dated up to today, or they hold a part of a shared claim. Before the sheet's cap is applied.
 */
function uncappedDueTotal(person: PersonView, mine: ClaimView[], rates: RateView[] | undefined, today: string, floor: string | undefined, late: Late | undefined, sharing?: Sharing): string {
  const rateToday = today ? rateOn(rates, gradeOn(person, today), today) : undefined;
  const figures = personFigures(person, mine, rates, floor, late, sharing);
  // A fixed figure, or a figure at a grade the person had up to today, or a held part, keeps the total.
  const kept = figures.some(({ claim: c, due: d, held }) => held || c.settledDue !== null || (isBound(c) && c.statedDue !== null)
    || (d !== 'n/a' && !!today && c.date <= today));
  if (rateToday === undefined && !kept) return 'n/a';
  return sumSkippingNa(figures.map((f) => f.due));
}

/** A due-total held to the sheet's cap (two decimals; null or undefined: no cap): the cap when above it. 'n/a' is not capped. */
export function capped(total: string, cap: string | null | undefined): string {
  if (total === 'n/a' || cap == null || cap === '') return total;
  return hundredths(total) > hundredths(cap) ? format(hundredths(cap)) : total;
}

/**
 * The cap in force for a person: the one in force on the date of their latest claim that counts (taken from the
 * dated settings recorded); with none that counts, or without the settings loaded, the cap given (today's).
 */
function capInForce(mine: ClaimView[], late: Late | undefined, cap: string | null | undefined, holds: ReturnType<typeof holdsOf>): string | null | undefined {
  if (late === undefined) return cap;
  let latest: string | undefined;
  for (const c of mine) {
    if (counts(c, holds) && (latest === undefined || c.date > latest)) latest = c.date;
  }
  return latest === undefined ? cap : settingOn(late.history, 'cap', latest, null);
}

/**
 * A person's due-total as everything shows and adds it up: the sum of their figures (see
 * uncappedDueTotal), held to the cap in force on the date of their latest claim that counts less their cut
 * total (not below 0.00).
 */
export function personDueTotal(person: PersonView, mine: ClaimView[], rates: RateView[] | undefined, today: string, floor: string | undefined, late: Late | undefined, cap: string | null | undefined, sharing?: Sharing): string {
  const inForce = capInForce(mine.filter((c) => c.personId === person.id), late, cap, holdsOf([person]));
  return capped(uncappedDueTotal(person, mine, rates, today, floor, late, sharing), capFor(person, inForce, sharing));
}

/** How far the sum of a person's figures is above their cap in force (see personDueTotal) less their cut total; 0.00 when it is not (or is n/a). */
export function personExcess(person: PersonView, mine: ClaimView[], rates: RateView[] | undefined, today: string, floor: string | undefined, late: Late | undefined, cap: string | null | undefined, sharing?: Sharing): string {
  const total = uncappedDueTotal(person, mine, rates, today, floor, late, sharing);
  if (total === 'n/a') return '0.00';
  const inForce = capInForce(mine.filter((c) => c.personId === person.id), late, cap, holdsOf([person]));
  return format(hundredths(total) - hundredths(capped(total, capFor(person, inForce, sharing))));
}
