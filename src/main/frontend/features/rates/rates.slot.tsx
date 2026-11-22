import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { GRADES } from '../people/people';
import type { Grade } from '../people/people';
import { dueKey } from '../due/due';
import { PCT, ratesKey, ratesPath, useRates } from './rates';
import type { Rate } from './rates';

/** The sheet's rate for each grade, and a form to set one. */
function Rates({ user, sheet }: { user: string; sheet: string }) {
  const rates = useRates(sheet);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [error, setError] = useState('');

  const list = rates.data ?? [];
  const rateOf = (g: Grade) => list.find((r) => r.grade === g);

  const save = useMutation({
    mutationFn: (body: { grade: Grade; pct: string }) =>
      putJson<Rate>(`${ratesPath(sheet)}/${body.grade}`, { user, pct: body.pct }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ratesKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setPct('');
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
    save.mutate({ grade, pct: p });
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
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const r = rateOf(g);
            return (
              <tr key={g} data-testid={r ? `rate-row-${g}-start` : undefined}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {r ? <span data-testid="rate-pct">{r.pct}</span> : rates.data ? 'n/a' : ''}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 5, Component: Rates });
