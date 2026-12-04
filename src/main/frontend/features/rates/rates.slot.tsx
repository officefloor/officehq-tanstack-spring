import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { GRADES } from '../people/peopleQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { NA, PCT, rateFor, ratesKey, setRate, useRates } from './ratesQuery';

// The sheet's rates: a form that sets a grade's rate, and the rate in force for each grade.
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
            <th>Rate (%)</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const pct = rateFor(rates.data, g);
            return (
              <tr key={g} data-testid={pct === undefined ? undefined : `rate-row-${g}-start`}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {rates.data ? (pct === undefined ? NA : <span data-testid="rate-pct">{pct}</span>) : ''}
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
  const [error, setError] = useState('');

  const save = useMutation({
    mutationFn: (v: { grade: string; pct: string }) => setRate(sheetId, v.grade, v.pct, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
      setPct('');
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
    save.mutate({ grade, pct: p });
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
