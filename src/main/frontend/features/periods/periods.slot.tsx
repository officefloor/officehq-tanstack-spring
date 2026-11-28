import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { counts, countsAsOf, heldIds, isOpen, statusAsOf, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { NA, claimDue, fixedDue, sumKnown, useRateByGrade, useRates } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { fiscalYearOf, useSheetFloor, useSheetInfo, useSheetLate, useSheetToday } from '../sheet/sheet';
import type { Late } from '../sheet/sheet';
import { claimPeriodDate, periodsKey, usePeriods } from './periods';
import { poolsKey } from '../pools/pools';
import type { Period } from './periods';
import { gradeOn } from '../people/people';
import { useFig } from '../locale/locale';

// The sheet's periods, added here: a name (unique on the sheet) and a from and to date, inclusive,
// no two overlapping. Each shows its due-total: the due figures of the claims whose due-by falls in it
// that counted by their status at the end of its last day, added up the same way as the sheet's
// due-total (a person whose due-total is n/a adds nothing), which is the sum of each person's figure for it (shown on their row). A period can be
// closed: its and every person's figures are then the ones fixed at that moment, and the
// server refuses any change to a claim whose due-by is inside it.
// A steward can reopen a closed period: its due-total is then live again. A steward can lock a period
// (and unlock it): a locked period cannot be reopened.

function Periods() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <PeriodsPanel key={sheet} />;
}

type Form = { name: string; from: string; to: string; cap: string };
const EMPTY: Form = { name: '', from: '', to: '', cap: '' };

/**
 * A person's live due-total for a period: the due as shown now of their claims dated in it that
 * counted by the status each had at the end of the period's last day (by its status log; a claim
 * added since does not count), less a deferred or held claim as the live rules say (0.00 when their
 * due-total is n/a; a claim whose due is n/a adds nothing).
 */
export function personPeriodDueLive(period: Period, person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late, classic = false): string {
  const held = heldIds([person]);
  const mine = claims.filter((c) => c.personId === person.id && (classic ? counts(c, held) : countsAsOf(c, period.to, held)));
  return personDueOf(mine, (c) => period.from <= claimPeriodDate(c) && claimPeriodDate(c) <= period.to, person, rates, byGrade, floor, late);
}

/**
 * A person's carried figure for a period: the due as shown now of their claims that count, belonging
 * to an earlier period (one ending before this one starts), that were still OPEN or PENDING at the
 * end of this period's last day by their status log (0.00 when their due-total is n/a, or nothing is
 * carried), plus their opening balance for the period (pasted). A closed (or soft-closed) period shows the figure fixed when it was closed (0.00 for a
 * person added since); reopened, it is live again.
 */
export function personPeriodCarried(period: Period, periods: Period[], person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  if (period.closed) return period.personCarried?.[String(person.id)] ?? sumKnown([]);
  const held = heldIds([person]);
  const mine = claims.filter((c) => c.personId === person.id && countsAsOf(c, period.to, held));
  const earlier = periods.filter((q) => q.to < period.from);
  const opening = period.personOpenings?.[String(person.id)] ?? sumKnown([]);
  const due = personDueOf(
    mine,
    (c) => {
      const status = statusAsOf(c, period.to);
      if (status === undefined || !isOpen(status)) return false;
      const d = claimPeriodDate(c);
      return earlier.some((q) => q.from <= d && d <= q.to);
    },
    person, rates, byGrade, floor, late,
  );
  return sumKnown([due, opening]);
}

/**
 * The sum of the dues of those of a person's counting claims (`mine`) that `pick` selects; 0.00 when
 * their due-total is n/a (a claim whose due is n/a adds nothing).
 */
function personDueOf(mine: Claim[], pick: (c: Claim) => boolean, person: Person, rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  const gradeToday = gradeOn(person, late.today);
  const noRateToday = gradeToday === undefined || !byGrade.has(gradeToday);
  if (noRateToday && !mine.some((c) => fixedDue(c) !== null
    // a figure at a grade the person had on the claim's date other than today's, or one dated up
    // to today (at a rate that has since ended)
    || ((gradeOn(person, c.date) !== gradeToday || c.date <= late.today) && claimDue(c, gradeOn(person, c.date), rates, floor, late) !== NA))) {
    return sumKnown([]); // their due-total is n/a
  }
  const dues = mine
    .filter(pick)
    .map((c) => claimDue(c, gradeOn(person, c.date), rates, floor, late));
  return sumKnown(dues.filter((d) => d !== NA));
}

/**
 * A period's classic due-total: as `periodDueTotal`, but counting each claim by its status now
 * (OPEN, PENDING and SETTLED count) rather than at the end of the period; a closed period shows the
 * figure fixed when it closed.
 */
export function periodDueTotalClassic(period: Period, people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  return sumKnown(
    people.map((p) =>
      period.closed
        ? (period.personTotals?.[String(p.id)] ?? sumKnown([]))
        : personPeriodDueLive(period, p, claims, rates, byGrade, floor, late, true),
    ),
  );
}

/**
 * A person's due-total for a period as shown: fixed when the period was closed (0.00 for a person
 * added since), else live.
 */
export function personPeriodDue(period: Period, person: Person, claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  if (period.closed) return period.personTotals?.[String(person.id)] ?? sumKnown([]);
  return personPeriodDueLive(period, person, claims, rates, byGrade, floor, late);
}

/** A period's due-total: the sum of every person's figure for it. */
export function periodDueTotal(period: Period, people: Person[], claims: Claim[], rates: Rate[], byGrade: Map<string, string>, floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  return sumKnown(people.map((p) => personPeriodDue(period, p, claims, rates, byGrade, floor, late)));
}

/**
 * How many claims belong to a period: those whose period date (due-by, else date) falls in it,
 * VOID and DELETED claims left out.
 */
export function periodClaimsCount(period: Period, claims: Claim[]): number {
  return claims.filter((c) => {
    if (c.status === 'VOID' || c.status === 'DELETED') return false;
    const d = claimPeriodDate(c);
    return period.from <= d && d <= period.to;
  }).length;
}

// A period's close, soft-close and reopen buttons; a refusal (closing a closed period, soft-closing one
// that is not open, reopening one that is not closed or soft-closed, or reopening by anyone but a steward) shows the period's error, which goes with the next
// action on the period.
function PeriodActions({ period }: { period: Period }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const act = useMutation({
    mutationFn: (action: 'close' | 'soft-close' | 'reopen' | 'lock' | 'unlock') =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheet)}/periods/${encodeURIComponent(period.name)}/${action}`,
        { by: user },
      ),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheet) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });
  const run = useSubmitOnce(act);
  return (
    <>
      <button type="button" data-testid="period-close" disabled={act.isPending} onClick={() => run('close')}>
        Close
      </button>
      <button type="button" data-testid="period-soft-close" disabled={act.isPending} onClick={() => run('soft-close')}>
        Soft close
      </button>
      <button type="button" data-testid="period-reopen" disabled={act.isPending} onClick={() => run('reopen')}>
        Reopen
      </button>
      <button type="button" data-testid="period-lock" disabled={act.isPending} onClick={() => run('lock')}>
        Lock
      </button>
      <button type="button" data-testid="period-unlock" disabled={act.isPending} onClick={() => run('unlock')}>
        Unlock
      </button>
      {act.isError && (
        <span data-testid="period-error">
          {act.variables === 'lock'
            ? 'Only a steward can lock a period, and only one not already locked.'
            : act.variables === 'unlock'
            ? 'Only a steward can unlock a period, and only a locked one.'
            : act.variables === 'reopen'
            ? 'Only a role the permission matrix allows (by default a steward) can reopen a period, and only a closed one that is not locked.'
            : act.variables === 'soft-close'
              ? 'Only an open period can be soft-closed, and only by a role that may close it (see the permission matrix).'
              : 'This period is already closed, or your role may not close it (see the permission matrix).'}
        </span>
      )}
    </>
  );
}

// Generate monthly periods: one per calendar month from the from-date's month to the to-date's month,
// named yyyy-mm, first to last day; a month whose name is taken or whose days overlap a period is left
// out. Or generate a fiscal year's twelve months the same way, from the first day of the sheet's fiscal
// start month in the year entered (yyyy). Shows how many were made (gone while the next press runs); a
// to-date before the from-date, or a year that is not yyyy, is refused with the error, which goes when
// either form is changed or submitted again.
// Or generate a calendar year's four quarters (yyyy-Q1 to yyyy-Q4) the same way.
type GenerateRequest =
  | { kind: 'range'; from: string; to: string }
  | { kind: 'fy'; year: string }
  | { kind: 'quarters'; year: string };

function GeneratePeriods() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [range, setRange] = useState({ from: '', to: '' });
  const [year, setYear] = useState('');
  const [qYear, setQYear] = useState('');
  const gen = useMutation({
    mutationFn: (v: GenerateRequest) =>
      v.kind === 'range'
        ? postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/generate`, {
            from: v.from.trim(),
            to: v.to.trim(),
            by: user,
          })
        : postJson<{ made: number }>(
            `/api/sheets/${encodeURIComponent(sheet)}/periods/${v.kind === 'fy' ? 'generate-fy' : 'generate-quarters'}`,
            { year: v.year.trim(), by: user },
          ),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheet) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });
  const submitGen = useSubmitOnce(gen);
  const change = (patch: Partial<typeof range>) => {
    setRange((r) => ({ ...r, ...patch }));
    if (gen.isError) gen.reset();
  };
  const changeYear = (value: string) => {
    setYear(value);
    if (gen.isError) gen.reset();
  };
  return (
    <>
      <form
        data-testid="period-generate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitGen({ kind: 'range', ...range });
        }}
      >
        <input data-testid="period-generate-from" placeholder="From yyyy-mm-dd" value={range.from} onChange={(e) => change({ from: e.target.value })} />
        <input data-testid="period-generate-to" placeholder="To yyyy-mm-dd" value={range.to} onChange={(e) => change({ to: e.target.value })} />
        <button type="submit" data-testid="period-generate" disabled={gen.isPending}>
          Generate monthly periods
        </button>
        {gen.isSuccess && (
          <span>
            {' '}Made <strong data-testid="period-generated">{gen.data.made}</strong>
          </span>
        )}
        {gen.isError && (
          <span data-testid="period-generate-error">
            {' '}
            {gen.variables?.kind === 'fy'
              ? 'Enter a fiscal year as yyyy.'
              : gen.variables?.kind === 'quarters'
              ? 'Enter a year as yyyy.'
              : 'Enter a from and to date as yyyy-mm-dd, the to-date not before the from-date.'}
          </span>
        )}
      </form>
      <form
        data-testid="period-generate-fy-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitGen({ kind: 'fy', year });
        }}
      >
        <input data-testid="period-generate-fy-year" placeholder="Fiscal year yyyy" inputMode="numeric" value={year} onChange={(e) => changeYear(e.target.value)} />
        <button type="submit" data-testid="period-generate-fy" disabled={gen.isPending}>
          Generate fiscal year
        </button>
      </form>
      <form
        data-testid="period-generate-quarters-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitGen({ kind: 'quarters', year: qYear });
        }}
      >
        <input
          data-testid="period-generate-quarters-year"
          placeholder="Year yyyy"
          inputMode="numeric"
          value={qYear}
          onChange={(e) => {
            setQYear(e.target.value);
            if (gen.isError) gen.reset();
          }}
        />
        <button type="submit" data-testid="period-generate-quarters" disabled={gen.isPending}>
          Generate quarters
        </button>
      </form>
    </>
  );
}

function PeriodsPanel() {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const periods = usePeriods();
  const people = usePeople();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const today = useSheetToday();
  const late = useSheetLate();
  const floor = useSheetFloor();
  const fiscalStart = useSheetInfo().data?.fiscalStartMonth;
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);

  const add = useMutation({
    mutationFn: (v: Form) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheet)}/periods`, {
        name: v.name.trim(),
        from: v.from.trim(),
        to: v.to.trim(),
        cap: v.cap.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheet) });
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    add.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(form);
  };

  const ready = people.isSuccess && claims.isSuccess && rates.isSuccess && today !== '' && floor !== '' && late !== undefined;

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <form onSubmit={submit} data-testid="period-form">
        <input data-testid="period-form-name" placeholder="Name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        <input data-testid="period-form-from" placeholder="From yyyy-mm-dd" value={form.from} onChange={(e) => change({ from: e.target.value })} />
        <input data-testid="period-form-to" placeholder="To yyyy-mm-dd" value={form.to} onChange={(e) => change({ to: e.target.value })} />
        <input data-testid="period-form-cap" placeholder="Open-claim cap (blank: none)" inputMode="numeric" value={form.cap} onChange={(e) => change({ cap: e.target.value })} />
        <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
          Add period
        </button>
        {add.isError && (
          <span data-testid="period-form-error">
            Enter a name not already used, and a from and to date as yyyy-mm-dd (from on or before to) that
            overlap no other period; a cap, if given, a whole number of at least 1.
          </span>
        )}
      </form>
      <GeneratePeriods key={sheet} />
      <table data-testid="periods-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due</th>
            <th>Closed</th>
            <th>FY</th>
            <th>Cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">
                {fig(
                  p.closed && p.closedTotal !== null
                    ? p.closedTotal
                    : ready
                      ? periodDueTotal(p, people.data, claims.data, rates.data, byGrade, floor, late)
                      : '',
                )}
              </td>
              <td data-testid="period-closed">{p.soft ? 'soft' : p.closed ? 'yes' : 'no'}</td>
              <td data-testid="period-fy">{fiscalStart === undefined ? '' : fiscalYearOf(p.from, fiscalStart)}</td>
              <td data-testid="period-cap">{fig(p.cap ?? '')}</td>
              <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
              <td data-testid="period-claims-count">{claims.isSuccess ? periodClaimsCount(p, claims.data) : ''}</td>
              <td>
                <PeriodActions period={p} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [HomeMain.fill({ order: 6, Component: Periods })];
