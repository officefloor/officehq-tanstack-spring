import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { GRADES } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { sheetKey, useSheet } from '../sheet/sheetQuery';
import { NA, PCT, importRates, isOwn, rateFor, ratesKey, setRate, useRates, withdrawRate } from './ratesQuery';
import { previewRate } from './ratePreview';
import { useClaims } from '../claims/claimsQuery';
import { usePeople } from '../people/peopleQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheetGrades } from '../grades/gradesQuery';

/** A from-date as the form takes it: yyyy-MM-dd, or blank for the beginning of time. */
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's rates: a form that sets a grade's rate from a date, the rate in force on the sheet's
// today for each grade, every rate each grade has, by from-date, and the rate calendar: the rate in
// force on the first of each month of the sheet's today's calendar year (n/a when none).
function Rates() {
  const grades = useSheetGrades();
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  // The rate form's error: also where a refused withdraw is shown.
  const [error, setError] = useState('');
  useEffect(() => setError(''), [sheetId]);

  const withdraw = useSingleMutation({
    mutationFn: (v: { grade: string; from: string | null }) => withdrawRate(sheetId, v.grade, v.from, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError('The rate could not be withdrawn: only a steward can withdraw a rate.'),
  });

  if (!user || !sheet.data) return null;
  // The rate calendar: the first of each month of the sheet's today's calendar year (yyyy-MM).
  const year = sheet.data.today.slice(0, 4);
  const months = Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`);

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RateForm sheetId={sheetId} user={user} error={error} setError={setError} />
      <RatePreview sheetId={sheetId} user={user} />
      <ImportRates sheetId={sheetId} user={user} />
      {rates.isError && <p role="alert">The rates could not be loaded.</p>}
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate in force today (%)</th>
            <th>Rates by from-date</th>
            {months.map((m) => (
              <th key={m}>{m}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => {
            const pct = rateFor(rates.data, g, sheet.data.today);
            const mine = (rates.data ?? []).filter((r) => r.grade === g && isOwn(r));
            return (
              <tr key={g}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>{rates.data ? (pct === undefined ? NA : pct) : ''}</td>
                <td>
                  <ul>
                    {mine.map((r) => (
                      <li key={r.from ?? 'start'} data-testid={`rate-row-${g}-${r.from ?? 'start'}`}>
                        from <span data-testid="rate-from">{r.from ?? 'start'}</span>:{' '}
                        <span data-testid="rate-pct">{r.pct}</span>%
                        {r.to !== null && (
                          <>
                            {' '}through <span data-testid="rate-to">{r.to}</span>
                          </>
                        )}{' '}
                        (v<span data-testid="rate-version">{r.version ?? 1}</span>){' '}
                        <button
                          type="button"
                          data-testid="rate-withdraw"
                          disabled={withdraw.isPending}
                          onClick={() => {
                            setError('');
                            withdraw.mutate({ grade: g, from: r.from });
                          }}
                        >
                          Withdraw
                        </button>
                      </li>
                    ))}
                  </ul>
                </td>
                {months.map((m) => {
                  const mp = rateFor(rates.data, g, `${m}-01`);
                  return (
                    <td key={m} data-testid={`rate-month-${g}-${m}`}>
                      {rates.data ? (mp === undefined ? NA : mp) : ''}
                    </td>
                  );
                })}
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

function RateForm({
  sheetId,
  user,
  error,
  setError,
}: {
  sheetId: string;
  user: string;
  error: string;
  setError: (e: string) => void;
}) {
  const grades = useSheetGrades();
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const save = useSingleMutation({
    mutationFn: (v: { grade: string; pct: string; from: string; to: string }) =>
      setRate(sheetId, v.grade, v.pct, v.from, v.to, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
      setPct('');
      setFrom('');
      setTo('');
    },
    onError: () => setError('The rate could not be set.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const p = pct.trim();
    if (!PCT.test(p)) {
      setError('A rate is a percent, 0.00 or more, with up to two decimals.');
      return;
    }
    const f = from.trim();
    if (f !== '' && !DATE.test(f)) {
      setError('A from-date is a date (yyyy-mm-dd), or blank for the beginning of time.');
      return;
    }
    const t = to.trim();
    if (t !== '' && !DATE.test(t)) {
      setError('A to-date is a date (yyyy-mm-dd), or blank for no end.');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError("A rate's to-date is on or after its from-date.");
      return;
    }
    save.mutate({ grade, pct: p, from: f, to: t });
  };

  return (
    <form onSubmit={submit} data-testid="rate-form">
      <label>
        Grade{' '}
        <select
          data-testid="rate-form-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value);
            setError('');
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        Rate (%){' '}
        <input
          data-testid="rate-form-pct"
          inputMode="decimal"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <label>
        From{' '}
        <input
          data-testid="rate-form-from"
          type="date"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <label>
        To{' '}
        <input
          data-testid="rate-form-to"
          type="date"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
        Set rate
      </button>
      {error && (
        <span data-testid="rate-form-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

// The rate import box: lines of grade,rate,from,to (the last two may be absent or blank). The
// server checks every line by the rate form's rules first; one refused line sets nothing. Otherwise
// each is set in order as the form sets it. Shows how many were set; cleared while an import runs.
function ImportRates({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [count, setCount] = useState<number | null>(null);
  const [error, setError] = useState('');
  useEffect(() => {
    setCount(null);
    setError('');
  }, [sheetId]);

  const run = useSingleMutation({
    mutationFn: (t: string) => importRates(sheetId, t, user),
    onSuccess: async (r) => {
      setText('');
      setCount(r.set);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
    onError: () => setError('The rates could not be imported: nothing was set.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setCount(null);
    setError('');
    if (!text.trim()) {
      setError('Paste at least one line of grade,rate,from,to.');
      return;
    }
    run.mutate(text);
  };

  return (
    <form onSubmit={submit} data-testid="import-rates-form">
      <textarea
        data-testid="import-rates"
        aria-label="Import rates (grade,rate,from,to)"
        placeholder="grade,rate,from,to"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="import-rates-submit" disabled={run.isPending}>
        Import rates
      </button>{' '}
      {count !== null && (
        <>
          Set <span data-testid="import-rates-set">{count}</span>
        </>
      )}
      {error && (
        <span data-testid="import-rates-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

// A candidate rate's effect on a grade's open claims: how many would show a different due, and by
// how much in all. Worked out on the screen from what is loaded; nothing is saved.
function RatePreview({ sheetId, user }: { sheetId: string; user: string }) {
  const grades = useSheetGrades();
  const people = usePeople(sheetId, user, true);
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const [grade, setGrade] = useState<string>('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<{ count: number; diff: string } | null>(null);
  const [error, setError] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setResult(null);
    const p = pct.trim();
    if (!PCT.test(p)) {
      setError('A rate is a percent, 0.00 or more, with up to two decimals.');
      return;
    }
    if (!people.data || !claims.data || !rates.data || floor === undefined || !late) {
      setError('The sheet is still loading; try again.');
      return;
    }
    setResult(previewRate(people.data, claims.data, rates.data, grade, p, floor, late));
  };

  return (
    <form onSubmit={submit} data-testid="rate-preview-form">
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
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        Candidate rate (%){' '}
        <input
          data-testid="rate-preview-pct"
          inputMode="decimal"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            setError('');
            setResult(null);
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-preview">
        Preview
      </button>{' '}
      {result && (
        <span>
          <span data-testid="rate-preview-count">{result.count}</span> claim(s) would change, by{' '}
          <span data-testid="rate-preview-diff">{result.diff}</span> in all
        </span>
      )}
      {error && (
        <span data-testid="rate-preview-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 5, Component: Rates });
