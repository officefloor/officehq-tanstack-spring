import { useFigure } from '../locale/useLocale';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useGrades } from '../people/usePeople';
import type { Grade } from '../people/usePeople';
import { useSheetToday } from '../sheet/useSheet';
import { rateOn, ratesKey, useRates } from './useRates';
import type { Rate } from './useRates';

/**
 * The sheet's rates: each grade's rate in force on the sheet's today (n/a when none applies), every
 * rate with its from- and to-date and its version count (setting a rate again keeps the old value
 * as an older version; the newest is in force), and the form that sets one (a blank from-date: from the beginning
 * of time; a blank to-date: no end; a to-date before the from-date is refused), and a calendar of
 * each grade's rate in force on the first day of each month of the sheet's today's year (n/a when none).
 */
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const fig = useFigure();
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const grades = useGrades(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { grade: Grade; pct: string; from: string | null; to: string | null; user: string }) =>
      putJson<Rate>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${body.grade}`,
        { pct: body.pct, from: body.from, to: body.to, user: body.user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
      setPct('');
      setFrom('');
      setTo('');
    },
  });

  // Withdrawing a rate's newest version (a steward only): a refusal shows the form's error element.
  const [withdrawError, setWithdrawError] = useState(false);
  const [withdrawing, setWithdrawing] = useState(false);
  const withdraw = async (r: Rate) => {
    save.reset();
    setWithdrawError(false);
    setWithdrawing(true);
    try {
      await postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${r.grade}/withdraw`,
        { from: r.from, user });
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    } catch {
      setWithdrawError(true);
    } finally {
      setWithdrawing(false);
    }
  };

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RatePreview sheetId={sheetId} />
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          // A rate that is missing, below 0.00 or with more than two decimals, or a from-date that
          // or to-date is not a date, or a to-date before the from-date, is refused (400).
          setWithdrawError(false);
          submit({ grade, pct: pct.trim(), from: from.trim() || null, to: to.trim() || null, user });
        }}
      >
        <select
          data-testid="rate-form-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            save.reset();
            setWithdrawError(false);
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>{g}</option>
          ))}
        </select>{' '}
        <input
          data-testid="rate-form-pct"
          placeholder="Rate %"
          inputMode="decimal"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            save.reset();
            setWithdrawError(false);
          }}
        />{' '}
        <input
          type="date"
          data-testid="rate-form-from"
          aria-label="From"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            save.reset();
            setWithdrawError(false);
          }}
        />{' '}
        <input
          type="date"
          data-testid="rate-form-to"
          aria-label="To"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            save.reset();
            setWithdrawError(false);
          }}
        />{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {(save.isError || withdrawError) && (
          <p role="alert" data-testid="rate-form-error">
            A rate is a percent of 0.00 or more, with at most two decimals, and optional valid from- and to-dates, the to-date not before the from-date.
          </p>
        )}
      </form>
      {rates.isError && <p role="alert" data-testid="rates-error">The rates could not be read.</p>}
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % today</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{fig(rateOn(rates.data, g, today) ?? 'n/a')}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-calendar">
        <thead>
          <tr>
            <th>Grade</th>
            {calendarMonths(today).map((m) => (
              <th key={m}>{m}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              {calendarMonths(today).map((m) => (
                <td key={m} data-testid={`rate-month-${g}-${m}`}>{fig(rateOn(rates.data, g, `${m}-01`) ?? 'n/a')}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-list">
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
          {(rates.data ?? []).filter((r) => r.level === 0).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? ''}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{fig(r.pct)}</td>
              <td data-testid="rate-version">{r.version}</td>
              <td>
                <button type="button" data-testid="rate-withdraw" disabled={withdrawing}
                  onClick={() => void withdraw(r)}>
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

/** The months (yyyy-mm) of the calendar year of the sheet's today; none while today is not known. */
function calendarMonths(today: string | undefined): string[] {
  if (today === undefined) return [];
  const year = today.slice(0, 4);
  return Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`);
}

/** What a candidate rate would change: how many claims show a different due, and the sum of the differences. */
type Preview = { count: number; diff: string };

/**
 * Previews a candidate rate for a grade on every date: how many OPEN and PENDING claims of people
 * on that grade would show a different due, and the sum of the differences. Nothing is saved. The
 * result goes as soon as the form is changed or submitted again.
 */
function RatePreview({ sheetId }: { sheetId: string }) {
  const fig = useFigure();
  const grades = useGrades(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<Preview | null>(null);
  const [error, setError] = useState(false);
  const [pending, setPending] = useState(false);

  const run = async () => {
    setResult(null);
    setError(false);
    setPending(true);
    try {
      const p = pct.trim();
      if (!/^\d+(\.\d{1,2})?$/.test(p)) throw new Error('bad rate');
      setResult(await getJson<Preview>(
        `/api/sheets/${encodeURIComponent(sheetId)}/rates/${grade}/preview?pct=${encodeURIComponent(p)}`));
    } catch {
      setError(true);
    } finally {
      setPending(false);
    }
  };

  return (
    <form
      data-testid="rate-preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        void run();
      }}
    >
      <select
        data-testid="rate-preview-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value as Grade);
          setError(false);
          setResult(null);
        }}
      >
        {grades.map((g) => (
          <option key={g} value={g}>{g}</option>
        ))}
      </select>{' '}
      <input
        data-testid="rate-preview-pct"
        placeholder="Candidate rate %"
        inputMode="decimal"
        value={pct}
        onChange={(e) => {
          setPct(e.target.value);
          setError(false);
          setResult(null);
        }}
      />{' '}
      <button type="submit" data-testid="rate-preview" disabled={pending}>
        Preview
      </button>
      {result && (
        <span>
          {' '}Claims changed: <span data-testid="rate-preview-count">{result.count}</span>
          {', '}difference: <span data-testid="rate-preview-diff">{fig(result.diff)}</span>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="rate-preview-error">
          A candidate rate is a percent of 0.00 or more, with at most two decimals.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 5, Component: Rates });
