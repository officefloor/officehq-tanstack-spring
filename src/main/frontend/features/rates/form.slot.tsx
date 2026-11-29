import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { useGrades, type Grade } from '../people/people';
import { useSheetToday } from '../sheet/today';
import { NA, PERCENT, rateOn, ratesKey, useRates, type Rate } from './rates';
import { useFigures } from '../locale/locale';

/** A from- or to-date the form accepts: blank (from the beginning / until the next rate) or YYYY-MM-DD. */
const FROM = /^(\d{4}-\d{2}-\d{2})?$/;

// The sheet's rates: each grade's rate in force on the sheet's today, every rate with its
// from-date and to-date, and one form that sets a rate for a grade and from-date (replacing one already set).
function Rates({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const fig = useFigures();
  const qc = useQueryClient();
  const rates = useRates(sheet);
  const today = useSheetToday(sheet);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: { grade: Grade; rate: string; from: string; to: string }) => {
      if (!PERCENT.test(body.rate) || !FROM.test(body.from) || !FROM.test(body.to)) return Promise.reject(new Error('rate'));
      if (body.from !== '' && body.to !== '' && body.to < body.from) return Promise.reject(new Error('rate'));
      return putJson<Rate>(`/api/sheets/${encodeURIComponent(sheet)}/rates/${body.grade}`, {
        rate: body.rate,
        from: body.from === '' ? null : body.from,
        to: body.to === '' ? null : body.to,
      });
    },
    onSuccess: async () => {
      setPct('');
      setFrom('');
      setTo('');
      await qc.invalidateQueries({ queryKey: ratesKey(sheet) });
    },
  });

  // a steward withdraws a rate's newest version: the one before it applies again; with none before it the rate is gone
  const withdraw = useMutation({
    mutationFn: (r: Rate) =>
      postJson<Rate | undefined>(`/api/sheets/${encodeURIComponent(sheet)}/rates/${r.grade}/withdraw`, { from: r.from }),
    onSettled: async () => {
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
            <th>Rate % today</th>
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{fig(rateOn(rates.data, g, today) ?? NA)}</td>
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
            <th />
          </tr>
        </thead>
        <tbody>
          {(rates.data ?? []).filter((r) => (r.level ?? 0) === 0).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{fig(r.rate)}</td>
              <td data-testid="rate-version">{r.version ?? 1}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    save.reset();
                    withdraw.reset();
                    withdraw.mutate(r);
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            withdraw.reset();
            return save.mutateAsync({ grade, rate: pct.trim(), from: from.trim(), to: to.trim() });
          });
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
              withdraw.reset();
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
          Rate %{' '}
          <input
            data-testid="rate-form-pct"
            placeholder="0.00"
            value={pct}
            onChange={(e) => {
              setPct(e.target.value);
              save.reset();
              withdraw.reset();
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
              save.reset();
              withdraw.reset();
            }}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            data-testid="rate-form-to"
            placeholder="YYYY-MM-DD (blank: until the next rate)"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              save.reset();
              withdraw.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {withdraw.isError && (
          <span data-testid="rate-form-error" role="alert">
            Only a steward may withdraw a rate.
          </span>
        )}
        {save.isError && (
          <span data-testid="rate-form-error" role="alert">
            Enter a rate of 0.00 or more with up to two decimals, and from- and to-dates as YYYY-MM-DD or blank (a to-date not before the from-date).
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 5, Component: Rates });
