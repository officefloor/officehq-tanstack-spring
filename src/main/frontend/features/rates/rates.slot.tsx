import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { GRADES } from '../people/usePeople';
import type { Grade } from '../people/usePeople';
import { rateFor, ratesKey, useRates } from './useRates';
import type { Rate } from './useRates';

/** The sheet's rate for each grade: shown (n/a when a grade has none), and set with the form. */
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const rates = useRates(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const queryClient = useQueryClient();
  const save = useMutation({
    mutationFn: (body: { grade: Grade; pct: string; user: string }) =>
      putJson<Rate>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${body.grade}`, { pct: body.pct, user: body.user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
      setPct('');
    },
  });

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // A rate that is missing, below 0.00 or with more than two decimals is refused (400).
          save.mutate({ grade, pct: pct.trim(), user });
        }}
      >
        <select
          data-testid="rate-form-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            save.reset();
          }}
        >
          {GRADES.map((g) => (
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
          }}
        />{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            A rate is a percent of 0.00 or more, with at most two decimals.
          </p>
        )}
      </form>
      {rates.isError && <p role="alert" data-testid="rates-error">The rates could not be read.</p>}
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const current = rateFor(rates.data, g);
            return (
              <tr key={g} data-testid={current === undefined ? undefined : `rate-row-${g}-start`}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  <span data-testid="rate-pct">{current ?? 'n/a'}</span>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5, Component: Rates });
