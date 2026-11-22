import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { GRADES } from '../people/people';
import type { Grade } from '../people/people';
import { dueKey } from '../due/due';
import { PCT, ratesKey, ratesPath, useRates, validDate } from './rates';
import type { Rate } from './rates';

/** The sheet's rates, the one in force on today for each grade, and a form to set one. */
function Rates({ user, sheet }: { user: string; sheet: string }) {
  const rates = useRates(sheet);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [error, setError] = useState('');

  const list = rates.data?.rates ?? [];
  const current = rates.data?.current ?? {};

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { grade: Grade; pct: string; from: string | null }) =>
      putJson<Rate>(`${ratesPath(sheet)}/${body.grade}`, { user, pct: body.pct, from: body.from }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ratesKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setPct('');
      setFrom('');
    },
    onError: () => setError('That rate could not be set.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const p = pct.trim();
    if (!PCT.test(p)) {
      setError('Type a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    const f = from.trim();
    if (f !== '' && !validDate(f)) {
      setError('Type the from-date as YYYY-MM-DD, or leave it blank for from the start.');
      return;
    }
    if (!once.take()) return;
    save.mutate({ grade, pct: p, from: f === '' ? null : f });
  };

  return (
    <section data-testid="rates-panel">
      <h2>Rates</h2>
      <form onSubmit={submit} data-testid="rate-form">
        <label>
          Grade{' '}
          <select
            data-testid="rate-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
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
          Rate %{' '}
          <input
            data-testid="rate-form-pct"
            placeholder="0.00"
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
            placeholder="YYYY-MM-DD (blank: from the start)"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              setError('');
            }}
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
      {rates.isError && <p role="alert" data-testid="rates-error">The rates could not be loaded.</p>}
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % today</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{rates.data ? (current[g] ?? 'n/a') : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {list.map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-pct">{r.pct}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 5, Component: Rates });
