import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser } from '../session/session';
import { GRADES } from '../people/people';
import { rateByGrade, ratesKey, setRate, useRates } from './rates';

type RateInput = { grade: string; pct: string };
const EMPTY: RateInput = { grade: 'A', pct: '' };

// The sheet's rates: one form sets a grade's rate (replacing the one it had), and the table shows
// each grade's current rate, or n/a when it has none.
function Rates({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const rates = useRates(sheetId);
  const [form, setForm] = useState<RateInput>(EMPTY);
  const current = rateByGrade(rates.data);

  const save = useMutation({
    mutationFn: (r: RateInput) => setRate(sheetId, r.grade, r.pct, user),
    onSuccess: async () => {
      setForm((f) => ({ ...f, pct: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  const change = (patch: Partial<RateInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // The server refuses a missing or negative percent, or one with more than two decimals.
          save.mutate(form);
        }}
      >
        <label>
          Grade{' '}
          <select data-testid="rate-form-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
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
            inputMode="decimal"
            value={form.pct}
            onChange={(e) => change({ pct: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <span data-testid="rate-form-error" role="alert">
            A rate needs a percent of 0.00 or more, below 1000, with up to two decimals.
          </span>
        )}
      </form>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const pct = current.get(g);
            return (
              <tr key={g} data-testid={pct !== undefined ? `rate-row-${g}-start` : undefined}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {pct !== undefined ? <span data-testid="rate-pct">{pct}</span> : 'n/a'}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 5, Component: Rates });
