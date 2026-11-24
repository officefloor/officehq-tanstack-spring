import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useGradeCodes } from '../grades/grades';
import { SheetMain } from '../../slots/defs/sheetMain';
import { countsFor, isOpen, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import { gradeOn } from '../people/people';
import type { Person } from '../people/people';
import { useSheetToday } from '../sheet/sheetToday';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';
import { NA, PCT, capped, claimDue, countingFigure, hundredths, rateOnChain, ratesKey, showDue, showHundredths, trimmedSum, useCap, type Cap, useFloor, useRateChain, useRateOn, useRates } from './rates';
import type { FloorOn } from './rates';
import type { Rate, RateOn, Rounding, RoundsBy } from './rates';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { useShowsColumn } from '../columns/columns';

type Fields = { grade: string; pct: string; from: string; to: string };
/** The months of a calendar year, as mm. */
const MONTHS = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'];

const EMPTY: Fields = { grade: 'A', pct: '', from: '', to: '' };

/** The sheet's rates, the rate in force on the sheet's today for each grade, and the form that sets one. */
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const rates = useRates(sheetId).data ?? [];
  const chain = useRateChain(sheetId);
  const today = useSheetToday(sheetId, user);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      postJson<Rate>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`, {
        user,
        grade: f.grade,
        from: f.from.trim() === '' ? null : f.from.trim(),
        to: f.to.trim() === '' ? null : f.to.trim(),
        rate: f.pct.trim(),
      }),
    onSuccess: async () => {
      setFields((prev) => ({ ...prev, pct: '', from: '', to: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
    onError: () => setError('That rate could not be set.'),
  });

  const withdraw = useMutation({
    mutationFn: (r: Rate) =>
      postJson<void>(
        `/api/sheets/${encodeURIComponent(sheetId)}/rates/${encodeURIComponent(r.grade)}/${r.from ?? 'start'}/withdraw`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
    onError: () => setError('That rate could not be withdrawn.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!PCT.test(fields.pct.trim())) {
      setError('Enter a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    const from = fields.from.trim();
    const to = fields.to.trim();
    if (from !== '' && to !== '' && to < from) {
      setError('A rate cannot end before it starts.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  return (
    <section data-testid="rates-panel">
      <h2>Rates</h2>
      <form data-testid="rate-form" onSubmit={submit}>
        <label>
          Grade{' '}
          <select data-testid="rate-form-grade" value={fields.grade} onChange={(e) => change({ grade: e.target.value })}>
            {gradeCodes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          Percent{' '}
          <input
            inputMode="decimal"
            data-testid="rate-form-pct"
            value={fields.pct}
            onChange={(e) => change({ pct: e.target.value })}
          />
        </label>{' '}
        <label>
          From{' '}
          <input
            type="date"
            data-testid="rate-form-from"
            value={fields.from}
            onChange={(e) => change({ from: e.target.value })}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            type="date"
            data-testid="rate-form-to"
            value={fields.to}
            onChange={(e) => change({ to: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {error && (
          <p role="alert" data-testid="rate-form-error">
            {error}
          </p>
        )}
      </form>
      <RatePreview sheetId={sheetId} user={user} />
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>In force today (%)</th>
          </tr>
        </thead>
        <tbody>
          {gradeCodes.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{(today && rateOnChain(chain, g, today)) || NA}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {today && (
        <table data-testid="rate-calendar">
          <thead>
            <tr>
              <th>Grade</th>
              {MONTHS.map((m) => (
                <th key={m}>{`${today.slice(0, 4)}-${m}`}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {gradeCodes.map((g) => (
              <tr key={g}>
                <td>{g}</td>
                {MONTHS.map((m) => {
                  const month = `${today.slice(0, 4)}-${m}`;
                  return (
                    <td key={m} data-testid={`rate-month-${g}-${month}`}>
                      {rateOnChain(chain, g, `${month}-01`) || NA}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>To</th>
            <th>Rate (%)</th>
            <th>Versions</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {rates.map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{r.rate}</td>
              <td data-testid="rate-version">{r.version ?? 1}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    setError('');
                    withdraw.mutate(r);
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

type Preview = { count: number; diff: string };

/** Preview a candidate rate for a grade on every date: how many OPEN and PENDING claims of people on
 *  that grade would show a different due, and the sum of the differences. Nothing is saved. A shown
 *  result is cleared as soon as the grade or percent is changed, so it never describes another candidate. */
function RatePreview({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const [grade, setGrade] = useState('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<Preview | null>(null);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  const run = async (e: FormEvent) => {
    e.preventDefault();
    setResult(null);
    setError('');
    if (!PCT.test(pct.trim())) {
      setError('Enter a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    setBusy(true);
    try {
      const q = new URLSearchParams({ user, grade, rate: pct.trim() });
      setResult(await getJson<Preview>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/preview?${q}`));
    } catch {
      setError('That preview could not be made.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <form data-testid="rate-preview-form" onSubmit={run}>
      <label>
        Preview grade{' '}
        <select
          data-testid="rate-preview-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
            setResult(null);
          }}
        >
          {gradeCodes.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        Candidate percent{' '}
        <input
          inputMode="decimal"
          data-testid="rate-preview-pct"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            setError('');
            setResult(null);
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-preview" disabled={busy}>
        Preview
      </button>
      {result && (
        <span>
          {' '}
          Claims changed: <strong data-testid="rate-preview-count">{result.count}</strong> Difference:{' '}
          <strong data-testid="rate-preview-diff">{result.diff}</strong>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="rate-preview-error">
          {error}
        </p>
      )}
    </form>
  );
}

/** A person's due-total: the sum of the already-rounded figures of their claims that count (OPEN, PENDING and
 *  SETTLED). A settled claim keeps its frozen figure; a claim bound by the person's last statement (PENDING too)
 *  keeps the figure it was bound to; any other is live — its amount times the grade's
 *  rate in force on the claim's date, rounded by the policy date. An overdue claim adds its late charge. Nothing that counts sums to 0.00. A live
 *  claim with no rate on its date has no figure: the total is n/a when no claim has a figure and the
 *  grade has no rate on the sheet's today, otherwise the sum of the figures there are. */
export function personFigures(person: Person, claims: Claim[], rate: RateOn, today: string, floor: FloorOn, late: Late,
  people: Person[] = []): bigint | null {
  const pct = today ? rate(gradeOn(person, today), today) : undefined;
  let total = 0n;
  let anyFigure = false;
  for (const { figure } of personParts(person, claims, people, rate, floor, late)) {
    total += figure;
    anyFigure = true;
  }
  return pct === undefined && !anyFigure ? null : total;
}

/** A holder's part of a due (hundredths): the due times the share (hundredths of a percent)
 *  divided by 100, rounded half to even to hundredths. */
export function sharePart(due: bigint, share: string): bigint {
  const n = due * hundredths(share);
  const d = 10000n;
  const neg = n < 0n;
  const a = neg ? -n : n;
  let q = a / d;
  const r = a % d;
  if (r * 2n > d || (r * 2n === d && q % 2n === 1n)) q += 1n;
  return neg ? -q : q;
}

/** Round a whole number divided by a power-of-ten divisor, the given way (symmetric about zero). */
function roundDiv(n: bigint, d: bigint, rounding: Rounding): bigint {
  const a = n < 0n ? -n : n;
  let q = a / d;
  const r = a % d;
  if (r * 2n > d || (r * 2n === d && (rounding === 'up' || q % 2n === 1n))) q += 1n;
  return n < 0n ? -q : q;
}

/** Each holder's part of a shared claim (hundredths), by person id, in the order shared. A settled
 *  claim keeps its parts as frozen: each holder's part of its frozen figure (`figure`). Otherwise a
 *  holder's part is the claim's amount times their share / 100, times the rate of the holder's own
 *  grade in force on the claim's date, / 100, rounded like the claim; null when their grade has no
 *  rate there (the part is 0.00, and no figure of theirs). */
export function holderParts(c: Claim, figure: bigint, people: Person[], rate: RateOn,
  roundsBy: RoundsBy): Map<number, bigint | null> {
  const out = new Map<number, bigint | null>();
  for (const h of c.shares ?? []) {
    if (c.settledDue !== null) {
      out.set(h.personId, sharePart(figure, h.share));
      continue;
    }
    const holder = people.find((p) => p.id === h.personId);
    const pct = holder ? rate(gradeOn(holder, c.date), c.date, c) : undefined;
    // hundredths × hundredths × hundredths, / 100 twice for the percents: back to hundredths by / 10^8.
    out.set(h.personId, pct === undefined ? null
      : roundDiv(hundredths(c.amount) * hundredths(h.share) * hundredths(pct), 100000000n, roundsBy(c)));
  }
  return out;
}

/** The figures (with late charges) a person counts, each with its claim: of their own claims that
 *  count, the due less the parts of the people it is shared with; of the claims shared with them
 *  that count for their own person, their part (see `holderParts`). A claim with no figure, or a
 *  part with no rate, adds nothing. */
export function personParts(person: Person, claims: Claim[], people: Person[], rate: RateOn, floor: FloorOn,
  late: Late): { claim: Claim; figure: bigint }[] {
  const out: { claim: Claim; figure: bigint }[] = [];
  for (const c of claims) {
    const shares = c.shares ?? [];
    if (c.personId === person.id) {
      if (!countsFor(c, person)) continue;
      const figure = withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor);
      if (figure === null) continue;
      let own = figure;
      for (const part of holderParts(c, figure, people, rate, late.roundsBy).values()) {
        if (part !== null) own -= part;
      }
      out.push({ claim: c, figure: own });
      continue;
    }
    const held = shares.find((h) => h.personId === person.id);
    if (!held) continue;
    const owner = people.find((p) => p.id === c.personId);
    if (!owner || !countsFor(c, owner)) continue;
    const figure = withLate(c, countingFigure(c, owner, rate, late.roundsBy), late, floor);
    if (figure === null) continue;
    const part = holderParts(c, figure, people, rate, late.roundsBy).get(person.id);
    if (part === null || part === undefined) continue;
    out.push({ claim: c, figure: part });
  }
  return out;
}

/** The date of a person's latest claim that counts, or null when none does: their cap is the one
 *  in force on it. */
export function latestCountingDate(person: Person, claims: Claim[]): string | null {
  let latest: string | null = null;
  for (const c of claims) {
    if (c.personId !== person.id || !countsFor(c, person)) continue;
    if (latest === null || c.date > latest) latest = c.date;
  }
  return latest;
}

/** A person's due-total as everything shows and adds it up: the sum of their figures
 *  ({@link personFigures}) held to their cap (the one in force on the date of their latest claim
 *  that counts); n/a is not capped. */
export function personDue(person: Person, claims: Claim[], rate: RateOn, today: string, floor: FloorOn, late: Late,
  cap: Cap, people: Person[] = []): bigint | null {
  return capped(personFigures(person, claims, rate, today, floor, late, people), cap(person.id, latestCountingDate(person, claims)));
}

/** A person's excess: how far the sum of their figures is above their cap (the sheet's cap less
 *  their cut total, not below 0.00), else 0.00. */
export function personExcess(person: Person, claims: Claim[], rate: RateOn, today: string, floor: FloorOn, late: Late,
  cap: Cap, people: Person[] = []): bigint {
  const sum = personFigures(person, claims, rate, today, floor, late, people);
  const held = cap(person.id, latestCountingDate(person, claims));
  return sum === null || held === null || sum <= held ? 0n : sum - held;
}

/** A person's settled-total and open-total: the figures of their claims that count (as in the
 *  due-total, late charges and floors included), split into SETTLED claims (at their frozen figures,
 *  corrections included) and OPEN or PENDING ones. The two add up to the untrimmed, uncapped
 *  due-total; a claim with no figure adds nothing. `scoreSettled` is the settled figures of the
 *  SETTLED claims that correct nothing (corrections left out), as the score counts them. */
export function personSplit(person: Person, claims: Claim[], rate: RateOn, floor: FloorOn, late: Late,
  people: Person[] = []): { settled: bigint; open: bigint; scoreSettled: bigint } {
  let settled = 0n;
  let open = 0n;
  let scoreSettled = 0n;
  for (const { claim: c, figure } of personParts(person, claims, people, rate, floor, late)) {
    if (c.status === 'SETTLED') {
      settled += figure;
      if (c.corrects === null || c.corrects === undefined || c.corrects === '') scoreSettled += figure;
    } else if (isOpen(c)) open += figure;
  }
  return { settled, open, scoreSettled };
}

function usePersonSplit(sheetId: string, user: string) {
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const people = usePeople(sheetId);
  return (person: Person) => personSplit(person, claims.data ?? [], rate, floor, late, people.data ?? []);
}

function SettledHead() {
  return <th>Settled total</th>;
}

function OpenHead() {
  return <th>Open total</th>;
}

function PersonSettledTotal({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const split = usePersonSplit(sheetId, user);
  return <td data-testid="person-settled-total">{showHundredths(split(person).settled)}</td>;
}

function PersonOpenTotal({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const split = usePersonSplit(sheetId, user);
  return <td data-testid="person-open-total">{showHundredths(split(person).open)}</td>;
}

/** The sheet's settled-total and open-total: everyone's figure added up, trimmed (see trimmedSum). */
function SplitTotals({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const split = usePersonSplit(sheetId, user);
  const splits = (people.data ?? []).map((p) => split(p));
  const settled = trimmedSum(splits.map((s) => s.settled));
  const open = trimmedSum(splits.map((s) => s.open));
  return (
    <section data-testid="split-rollup">
      <p>
        Settled total: <strong data-testid="rollup-settled-total">{showHundredths(settled)}</strong>{' '}
        Open total: <strong data-testid="rollup-open-total">{showHundredths(open)}</strong>
      </p>
    </section>
  );
}

function DueHead({ sheetId, user }: { sheetId: string; user: string }) {
  const shows = useShowsColumn(sheetId, user);
  return shows('due-total') ? <th>Due total</th> : <></>;
}

function ExcessHead({ sheetId, user }: { sheetId: string; user: string }) {
  const shows = useShowsColumn(sheetId, user);
  return shows('excess') ? <th>Excess</th> : <></>;
}

/** Each person's due-total as the row shows it (null for n/a), for sorting the list by it. */
export function usePersonDueOf(sheetId: string, user: string): (person: Person) => bigint | null {
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const people = usePeople(sheetId);
  return (person: Person) => personDue(person, claims.data ?? [], rate, today, floor, late, cap, people.data ?? []);
}

function PersonDueTotal({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const people = usePeople(sheetId);
  if (!shows('due-total')) return <></>;
  return <td data-testid="person-due-total">{showDue(personDue(person, claims.data ?? [], rate, today, floor, late, cap, people.data ?? []))}</td>;
}

function PersonExcess({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const people = usePeople(sheetId);
  if (!shows('excess')) return <></>;
  return <td data-testid="person-excess">{showHundredths(personExcess(person, claims.data ?? [], rate, today, floor, late, cap, people.data ?? []))}</td>;
}

function ClaimDue({ sheetId, user, person, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  return (
    <span>
      due <span data-testid="claim-due">{showDue(withLate(claim, claimDue(claim, person, rate, late.roundsBy), late, floor))}</span>
    </span>
  );
}

/** The sheet's due-total: everyone's due-total added up, skipping n/a, trimmed (see trimmedSum). */
export function useSheetDueTotal(sheetId: string, user: string): bigint {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const cap = useCap(sheetId);
  const figures = (people.data ?? [])
    .map((p) => personDue(p, claims.data ?? [], rate, today, floor, late, cap, people.data ?? []))
    .filter((d): d is bigint => d != null);
  return trimmedSum(figures);
}

function DueTotal({ sheetId, user }: { sheetId: string; user: string }) {
  const total = useSheetDueTotal(sheetId, user);
  return (
    <section data-testid="due-rollup">
      <p>
        Due total: <strong data-testid="rollup-due-total">{showHundredths(total)}</strong>
      </p>
    </section>
  );
}

/** The due of each calendar month (yyyy-mm) any claim on the sheet is dated in: the figures of
 *  that month's claims that count (as in the due-total, late charges and floors included), added
 *  up untrimmed and uncapped; a month with no counting figure shows 0.00. */
export function monthlyDue(people: Person[], claims: Claim[], rate: RateOn, floor: FloorOn, late: Late): [string, bigint][] {
  const byId = new Map(people.map((p) => [p.id, p]));
  const months = new Map<string, bigint>();
  for (const c of claims) {
    const month = c.date.slice(0, 7);
    if (!months.has(month)) months.set(month, 0n);
    const person = byId.get(c.personId);
    if (person === undefined || !countsFor(c, person)) continue;
    const figure = withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor);
    if (figure !== null) months.set(month, months.get(month)! + figure);
  }
  return [...months.entries()].sort(([a], [b]) => (a < b ? -1 : a > b ? 1 : 0));
}

function MonthlyTotals({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const months = monthlyDue(people.data ?? [], claims.data ?? [], rate, floor, late);
  return (
    <section data-testid="monthly-rollup">
      <h2>Due by month</h2>
      <table>
        <thead>
          <tr>
            <th>Month</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {months.map(([month, total]) => (
            <tr key={month} data-testid={`month-${month}`}>
              <td>{month}</td>
              <td data-testid={`month-${month}-due-total`}>{showHundredths(total)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contributions = [
  SheetMain.fill({ order: 5, Component: Rates }),
  PeopleHead.fill({ order: 30, Component: DueHead }),
  PersonRow.fill({ order: 30, Component: PersonDueTotal }),
  PeopleHead.fill({ order: 31, Component: ExcessHead }),
  PersonRow.fill({ order: 31, Component: PersonExcess }),
  ClaimRow.fill({ order: 10, Component: ClaimDue }),
  SheetMain.fill({ order: 25, Component: DueTotal }),
  PeopleHead.fill({ order: 32, Component: SettledHead }),
  PersonRow.fill({ order: 32, Component: PersonSettledTotal }),
  PeopleHead.fill({ order: 33, Component: OpenHead }),
  PersonRow.fill({ order: 33, Component: PersonOpenTotal }),
  SheetMain.fill({ order: 26, Component: SplitTotals }),
  SheetMain.fill({ order: 28, Component: MonthlyTotals }),
];
