import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { GRADES } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { NA, PCT, rateFor, ratesKey, setRate, useRates } from './ratesQuery';

/** A from-date as the form takes it: yyyy-MM-dd, or blank for the beginning of time. */
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's rates: a form that sets a grade's rate from a date, the rate in force on the sheet's
// today for each grade, and every rate each grade has, by from-date.
function Rates() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const rates = useRates(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <RateForm sheetId={sheetId} user={user} />
      {rates.isError && <p role="alert">The rates could not be loaded.</p>}
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate in force today (%)</th>
            <th>Rates by from-date</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const pct = rateFor(rates.data, g, sheet.data.today);
            const mine = (rates.data ?? []).filter((r) => r.grade === g);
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
                        )}
                      </li>
                    ))}
                  </ul>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

function RateForm({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<string>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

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
          {GRADES.map((g) => (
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

export const contribution = HomeMain.fill({ order: 5, Component: Rates });
