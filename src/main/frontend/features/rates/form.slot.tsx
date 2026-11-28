import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { HomePage } from '../../slots/defs/homePage';
import { GRADES, type Grade } from '../people/people';
import { NA, PERCENT, rateByGrade, ratesKey, useRates, type Rate } from './rates';

// The sheet's rate for each grade: shown per grade, and set (or replaced) through one form.
function Rates({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const rates = useRates(sheet);
  const byGrade = rateByGrade(rates.data);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');

  const save = useMutation({
    mutationFn: (body: { grade: Grade; rate: string }) => {
      if (!PERCENT.test(body.rate)) return Promise.reject(new Error('rate'));
      return putJson<Rate>(`/api/sheets/${encodeURIComponent(sheet)}/rates/${body.grade}`, { rate: body.rate });
    },
    onSuccess: async () => {
      setPct('');
      await qc.invalidateQueries({ queryKey: ratesKey(sheet) });
    },
  });

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <table>
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const rate = byGrade.get(g);
            return (
              <tr key={g} data-testid={rate === undefined ? undefined : `rate-row-${g}-start`}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {rate === undefined ? NA : <span data-testid="rate-pct">{rate}</span>}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ grade, rate: pct.trim() });
        }}
      >
        <label>
          Grade{' '}
          <select
            data-testid="rate-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
              save.reset();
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
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <span data-testid="rate-form-error" role="alert">
            Enter a rate of 0.00 or more with up to two decimals.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 5, Component: Rates });
