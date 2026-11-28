import { Col } from '../people/columns';
import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson, putJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useGrades, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { counts, heldIds, retiredIds, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { NA, applyShareRate, claimRateOn, isOwnRate, rateOn, roundingOf, capTotal, claimDue, difference, excessOver, fixedDue, ratesKey, sumKnown, trimmedSum, useRateByGrade, useRates, weightedSum } from './rates';
import { capOn, useSheetFloor, useSheetLate, useSheetToday } from '../sheet/sheet';
import type { Late } from '../sheet/sheet';
import type { Rate } from './rates';
import { gradeOn } from '../people/people';
import { RatePreview } from './ratePreview';
import { useFig } from '../locale/locale';

// The sheet's rates for each grade, each from a from-date (or from the start), set here; and the due
// they give: each person's due-total (their counted claims' rounded due figures added up; n/a when
// their grade has no rate today and no settled figure) and the sheet's due-total (everyone's added
// up, skipping n/a).

function Rates() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <RatesPanel key={sheet} />;
}

type Form = { grade: string; pct: string; from: string; to: string };
const EMPTY: Form = { grade: 'A', pct: '', from: '', to: '' };

function RatesPanel() {
  const grades = useGrades();
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);

  const save = useMutation({
    mutationFn: (v: Form) =>
      putJson<Rate>(`/api/sheets/${encodeURIComponent(sheet)}/rates/${encodeURIComponent(v.grade)}`, {
        pct: v.pct.trim(),
        from: v.from.trim(),
        to: v.to.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm((f) => ({ ...f, pct: '', from: '', to: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheet) });
    },
  });
  const submitSave = useSubmitOnce(save);

  // withdraw a rate's newest version (a steward only); its refusal shows in the form's error
  const withdraw = useMutation({
    mutationFn: (r: Rate) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/rates/${encodeURIComponent(r.grade)}/withdraw`, {
        from: r.from ?? '',
        by: user,
      }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submitWithdraw = useSubmitOnce(withdraw);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
    withdraw.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    withdraw.reset();
    submitSave(form);
  };

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <form onSubmit={submit} data-testid="rate-form">
        <select data-testid="rate-form-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <input
          data-testid="rate-form-pct"
          placeholder="Percent"
          inputMode="decimal"
          value={form.pct}
          onChange={(e) => change({ pct: e.target.value })}
        />
        <input
          data-testid="rate-form-from"
          placeholder="From yyyy-mm-dd (always)"
          value={form.from}
          onChange={(e) => change({ from: e.target.value })}
        />
        <input
          data-testid="rate-form-to"
          placeholder="To yyyy-mm-dd (no end)"
          value={form.to}
          onChange={(e) => change({ to: e.target.value })}
        />
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {withdraw.isError && (
          <span data-testid="rate-form-error">Only a steward may withdraw a rate.</span>
        )}
        {save.isError && (
          <span data-testid="rate-form-error">
            Enter a percent of 0.00 or more (up to two decimals) and a from-date and to-date as yyyy-mm-dd (or blank), the to-date not before the from-date.
          </span>
        )}
      </form>
      <RateImport />
      <table data-testid="rates-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % today</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g} data-testid={`rate-current-row-${g}`}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{fig(rates.isSuccess && today ? (byGrade.get(g) ?? NA) : '')}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <RateCalendar />
      <table data-testid="rate-rows">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>To</th>
            <th>Rate %</th>
            <th>Versions</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(rates.data ?? []).filter(isOwnRate).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td data-testid="rate-grade">{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{fig(r.pct)}</td>
              <td data-testid="rate-version">{r.version ?? 1}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    save.reset();
                    withdraw.reset();
                    submitWithdraw(r);
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <RatePreview />
    </section>
  );
}

const MONTHS = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'];

/**
 * The rate calendar: for each grade and each month of the sheet's today's calendar year, the rate in
 * force on the first day of that month (n/a when none).
 */
function RateCalendar() {
  const grades = useGrades();
  const fig = useFig();
  const rates = useRates();
  const today = useSheetToday();
  if (!rates.isSuccess || !today) return null;
  const year = today.slice(0, 4);
  return (
    <table data-testid="rate-calendar">
      <thead>
        <tr>
          <th>Grade</th>
          {MONTHS.map((m) => (
            <th key={m}>{`${year}-${m}`}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {grades.map((g) => (
          <tr key={g} data-testid={`rate-calendar-row-${g}`}>
            <td>{g}</td>
            {MONTHS.map((m) => (
              <td key={m} data-testid={`rate-month-${g}-${year}-${m}`}>
                {fig(rateOn(rates.data, g, `${year}-${m}-01`) ?? NA)}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/**
 * The rate import box: lines of grade,rate,from,to (from and to may be absent or blank), each set as
 * the rate form would, in order. If any line breaks the form's rules nothing is set and the box shows
 * an error. Shows how many were set; the count is gone while the next import runs.
 */
function RateImport() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  const importRates = useMutation({
    mutationFn: (t: string) =>
      postJson<{ set: number }>(`/api/sheets/${encodeURIComponent(sheet)}/rates/import`, { text: t, by: user }),
    // rates move every due figure: the sheet's data is re-read behind the count
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(importRates);

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(text);
  };

  return (
    <form onSubmit={onSubmit} data-testid="import-rates-form">
      <textarea
        data-testid="import-rates"
        placeholder="grade,rate,from,to — one rate per line"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          if (importRates.isError) importRates.reset();
        }}
      />
      <button type="submit" data-testid="import-rates-submit" disabled={importRates.isPending}>
        Import rates
      </button>
      {importRates.isSuccess && (
        <span>
          {' '}Set <strong data-testid="import-rates-set">{importRates.data.set}</strong>
        </span>
      )}
      {importRates.isError && (
        <span data-testid="import-rates-error">
          {' '}Each line needs a grade (A, B or C), a percent of 0.00 or more (up to two decimals) and
          optional from- and to-dates as yyyy-mm-dd, the to-date not before the from-date; nothing was set.
        </span>
      )}
    </form>
  );
}

function DueTotalHead() {
  return <th>Due</th>;
}

/**
 * A person's due-total: the already-rounded due figures of their claims that count, added up
 * (0.00 with none), each claim at the grade in force on its date. When the grade in force today has
 * no rate today it is n/a — unless a settled or stated claim that counts keeps a figure, or one made
 * at another grade or dated up to today has a figure, when it is the sum of the figures there are.
 * It is at most the sheet's cap less their cut total, not below 0.00 (when there is a cap); an n/a is not capped.
 */
export function personDueTotal(person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  return capTotal(personDueSum(person, claims, rates, byGrade, floor, late), personCap(person, claims, late), late.cuts?.[person.id]);
}

/** A person's cap: the one in force on the date of their latest own claim that counts (none: on the sheet's today). */
export function personCap(person: Person, claims: Claim[], late: Late): string | null {
  const held = heldIds([person]);
  return capOn(late, claims.filter((c) => c.personId === person.id && counts(c, held)).map((c) => c.date));
}

/** A person's excess: how far the sum of their figures is above the sheet's cap less their cut total (0.00 when not). */
export function personExcess(person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  return excessOver(personDueSum(person, claims, rates, byGrade, floor, late), personCap(person, claims, late), late.cuts?.[person.id]);
}

/** A holder's part of a claim's due: the due times the share divided by 100, rounded half to even (n/a stays n/a). */
export function sharePart(due: string, pct: string): string {
  return due === NA ? NA : weightedSum([{ value: due, pct }]);
}

/**
 * A holder's part of a shared claim. A settled claim keeps its parts as frozen: its due times the
 * share divided by 100, rounded half to even. Otherwise the claim's amount times the share divided by
 * 100, times the rate of the holder's own grade (`grade`, as on the claim's date) in force on the
 * claim's date divided by 100, rounded like the claim (n/a when that grade has no rate).
 */
export function holderPart(c: Claim, due: string, pct: string, grade: string | null | undefined, rates: Rate[], late: Late): string {
  if (c.settledDue !== null) return sharePart(due, pct);
  const rate = claimRateOn(rates, grade ?? undefined, c.date, c.addedSeq);
  return rate === undefined ? NA : applyShareRate(c.amount, pct, rate, roundingOf(c, late));
}

/** What a claim's own person keeps of its due: the due less the holders' parts (a part that is n/a takes 0.00; n/a stays n/a). */
export function ownPart(c: Claim, due: string, rates: Rate[], late: Late): string {
  return (c.shares ?? []).reduce((left, s) => {
    if (left === NA) return NA;
    const part = holderPart(c, due, s.pct, s.grade, rates, late);
    return part === NA ? left : difference(left, part);
  }, due);
}

/** One figure a person's totals count: of their own claim (what they keep of it) or their part of one shared with them. */
export type PersonFigure = { claim: Claim; due: string; own: boolean };

/**
 * The figures a person's due-total counts: their own claims that count, each at its due less the
 * holders' parts, and their part of each claim shared with them that counts for its own person.
 */
export function personFigures(person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): PersonFigure[] {
  const figures: PersonFigure[] = [];
  for (const c of claims) {
    if (c.personId === person.id) {
      if (counts(c, heldIds([person]))) {
        figures.push({ claim: c, due: ownPart(c, claimDue(c, gradeOn(person, c.date), rates, floor, late), rates, late), own: true });
      }
      continue;
    }
    const share = (c.shares ?? []).find((s) => s.personId === person.id);
    if (!share || !counts(c, c.ownerRetired ? retiredIds([{ id: c.personId, retiredNow: true }]) : undefined)) continue;
    figures.push({ claim: c, due: holderPart(c, claimDue(c, c.ownerGrade ?? undefined, rates, floor, late), share.pct, gradeOn(person, c.date), rates, late), own: false });
  }
  return figures;
}

/** The sum of a person's figures before the cap (n/a as for the due-total; a part held of a shared claim is a figure). */
export function personDueSum(person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  const figures = personFigures(person, claims, rates, floor, late);
  const gradeToday = gradeOn(person, late.today);
  const noRateToday = gradeToday === undefined || !byGrade.has(gradeToday);
  if (noRateToday && !figures.some((f) => (f.own ? (fixedDue(f.claim) !== null
    // a figure at a grade the person had on the claim's date other than today's, or one dated up to
    // today (at a rate that has since ended)
    || ((gradeOn(person, f.claim.date) !== gradeToday || f.claim.date <= late.today) && f.due !== NA)) : f.due !== NA))) return NA;
  return sumKnown(figures.map((f) => f.due));
}

function DueTotal({ person }: { person: Person }) {
  const fig = useFig();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return <Col k="due-total"><td data-testid="person-due-total" /></Col>;
  return <Col k="due-total"><td data-testid="person-due-total">{fig(personDueTotal(person, claims.data, rates.data, byGrade, floor, late))}</td></Col>;
}

function ExcessHead() {
  return <th>Excess</th>;
}

function Excess({ person }: { person: Person }) {
  const fig = useFig();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return <Col k="excess"><td data-testid="person-excess" /></Col>;
  return <Col k="excess"><td data-testid="person-excess">{fig(personExcess(person, claims.data, rates.data, byGrade, floor, late))}</td></Col>;
}

/**
 * The sheet's due-total: everyone's due-totals added up (an n/a adds nothing), less the single
 * highest and lowest when three or more have a figure; '' while loading.
 */
export function useSheetDueTotal(): string {
  const claims = useClaims();
  const people = usePeople();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  const ready = claims.isSuccess && people.isSuccess && rates.isSuccess && today !== '' && floor !== '' && late;
  return ready ? sheetDueTotalOf(people.data, claims.data, rates.data, byGrade, floor, late) : '';
}

/** One person's due-total as their row shows it; '' while loading or when there is no person. */
export function usePersonDueTotal(person: Person | undefined): string {
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!person || !claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return '';
  return personDueTotal(person, claims.data, rates.data, byGrade, floor, late);
}

/** Some people's due-totals as their rows show them, added up (n/a adds nothing; 0.00 for no one); '' while loading. */
export function usePeopleDueTotal(people: Person[] | undefined): string {
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (!people || !claims.isSuccess || !rates.isSuccess || !today || !floor || !late) return '';
  return sumKnown(people.map((p) => personDueTotal(p, claims.data, rates.data, byGrade, floor, late)));
}

/** A sheet's due-total (see `useSheetDueTotal`) from its people, claims, rates and settings as read. */
export function sheetDueTotalOf(people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  return trimmedSum(people.map((p) => personDueTotal(p, claims, rates, byGrade, floor, late)));
}

/** A sheet's classic due-total: everyone's due-totals added up (an n/a adds nothing), with no trimming. */
export function sheetDueTotalClassicOf(people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  return sumKnown(people.map((p) => personDueTotal(p, claims, rates, byGrade, floor, late)));
}

function DueRollup() {
  const fig = useFig();
  const total = useSheetDueTotal();
  return (
    <section data-testid="rollup-due">
      Due total <strong data-testid="rollup-due-total">{fig(total)}</strong>
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 5, Component: Rates }),
  HomeMain.fill({ order: 25, Component: DueRollup }),
  PersonColumnHeads.fill({ order: 20, Component: DueTotalHead }),
  PersonColumns.fill({ order: 20, Component: DueTotal }),
  PersonColumnHeads.fill({ order: 21, Component: ExcessHead }),
  PersonColumns.fill({ order: 21, Component: Excess }),
];
