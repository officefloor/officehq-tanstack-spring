import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { GRADES } from '../people/people';
import { useSheetToday } from '../sheet/sheet';
import { rateOn, ratesKey, setRate, useRates } from './rates';

type RateInput = { grade: string; pct: string; from: string };
const EMPTY: RateInput = { grade: 'A', pct: '', from: '' };

// The sheet's rates: one form sets a grade's rate from a from-date (none: from the beginning of
// time), replacing the one that grade had for that from-date. One table shows each grade's rate in
// force on the sheet's today (n/a when none), another every rate the sheet holds.
function Rates({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const rates = useRates(sheetId);
  const [form, setForm] = useState<RateInput>(EMPTY);
  const today = useSheetToday();

  const save = useMutation({
    mutationFn: (r: RateInput) => setRate(sheetId, r.grade, r.pct, r.from, user),
    onSuccess: async () => {
      setForm((f) => ({ ...f, pct: '', from: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  const submitOnce = useSubmitOnce();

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
          // The server refuses a missing or negative percent, or one with more than two decimals.
          // A submit made while one is unanswered is dropped.
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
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
        <label>
          From{' '}
          <input data-testid="rate-form-from" type="date" value={form.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <span data-testid="rate-form-error" role="alert">
            A rate needs a percent of 0.00 or more, below 1000, with up to two decimals, and a valid from-date if any.
          </span>
        )}
      </form>
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % on {today}</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{rateOn(rates.data, g, today) ?? 'n/a'}</td>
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
          {(rates.data ?? []).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? ''}</td>
              <td data-testid="rate-pct">{r.pct}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 5, Component: Rates });
