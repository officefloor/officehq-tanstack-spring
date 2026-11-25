import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { sheetKey, useSheetToday } from '../sheet/sheet';
import { importRates, ownRates, previewRate, rateOn, ratesKey, setRate, useRates, withdrawRate } from './rates';
import { useSheetGrades } from '../grades/grades';

type RateInput = { grade: string; pct: string; from: string; to: string };
// The twelve months (YYYY-MM) of the calendar year of the given date.
function calendarMonths(today: string): string[] {
  const year = today.slice(0, 4);
  return Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`);
}

const EMPTY: RateInput = { grade: 'A', pct: '', from: '', to: '' };

// The sheet's rates: one form sets a grade's rate from a from-date (none: from the beginning of
// time) through an optional to-date, replacing the one that grade had for that from-date. One table shows each grade's rate in
// force on the sheet's today (n/a when none), another every rate the sheet holds, and a calendar
// of each grade's rate in force on the first day of each month of today's calendar year.
function Rates({ sheetId }: { sheetId: string }) {
  const sheetGrades = useSheetGrades(sheetId);
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const rates = useRates(sheetId);
  const [form, setForm] = useState<RateInput>(EMPTY);
  const today = useSheetToday();

  const save = useMutation({
    mutationFn: (r: RateInput) => setRate(sheetId, r.grade, r.pct, r.from, r.to, user),
    onSuccess: async () => {
      setForm((f) => ({ ...f, pct: '', from: '', to: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  // A steward withdraws a rate's newest version (a button on its row); anyone else is refused, the
  // refusal shown as the rate form's error until the form changes or the next rate action.
  const withdraw = useMutation({
    mutationFn: (r: { grade: string; from: string | null }) => withdrawRate(sheetId, r.grade, r.from, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });

  const submitOnce = useSubmitOnce();

  // The preview: a grade and a candidate percent; nothing is saved. Its result is cleared when the
  // form changes or the preview is pressed again.
  const [previewForm, setPreviewForm] = useState({ grade: 'A', pct: '' });
  const preview = useMutation({
    mutationFn: (p: { grade: string; pct: string }) => previewRate(sheetId, p.grade, p.pct, user),
  });
  const changePreview = (patch: Partial<{ grade: string; pct: string }>) => {
    setPreviewForm((f) => ({ ...f, ...patch }));
    preview.reset();
  };

  const change = (patch: Partial<RateInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
    withdraw.reset();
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
            withdraw.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          Grade{' '}
          <select data-testid="rate-form-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
            {sheetGrades.map((g) => (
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
        <label>
          To{' '}
          <input data-testid="rate-form-to" type="date" value={form.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <span data-testid="rate-form-error" role="alert">
            A rate needs a percent of 0.00 or more, below 1000, with up to two decimals, a valid from-date if any, and a to-date (if any) not before the from-date.
          </span>
        )}
        {withdraw.isError && (
          <span data-testid="rate-form-error" role="alert">
            Only a steward may withdraw a rate.
          </span>
        )}
      </form>
      <form
        data-testid="rate-preview-form"
        onSubmit={(e) => {
          e.preventDefault();
          if (preview.isPending) return;
          preview.reset();
          preview.mutate(previewForm);
        }}
      >
        <label>
          Preview grade{' '}
          <select
            data-testid="rate-preview-grade"
            value={previewForm.grade}
            onChange={(e) => changePreview({ grade: e.target.value })}
          >
            {sheetGrades.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          Candidate rate %{' '}
          <input
            data-testid="rate-preview-pct"
            inputMode="decimal"
            value={previewForm.pct}
            onChange={(e) => changePreview({ pct: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-preview" disabled={preview.isPending}>
          Preview
        </button>
        {preview.isSuccess && (
          <span>
            {' '}
            Claims changed: <span data-testid="rate-preview-count">{preview.data.count}</span>, difference:{' '}
            <span data-testid="rate-preview-diff"><Fig v={preview.data.diff} /></span>
          </span>
        )}
        {preview.isError && (
          <span data-testid="rate-preview-error" role="alert">
            A preview needs a percent of 0.00 or more, below 1000, with up to two decimals.
          </span>
        )}
      </form>
      <RateImport sheetId={sheetId} />
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % on {today}</th>
          </tr>
        </thead>
        <tbody>
          {sheetGrades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}><Fig v={rateOn(rates.data, g, today) ?? 'n/a'} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-calendar">
        <thead>
          <tr>
            <th>Grade</th>
            {calendarMonths(today).map((m) => (
              <th key={m}>{m}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {sheetGrades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              {calendarMonths(today).map((m) => (
                <td key={m} data-testid={`rate-month-${g}-${m}`}>
                  <Fig v={rateOn(rates.data, g, `${m}-01`) ?? 'n/a'} />
                </td>
              ))}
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
            <th></th>
          </tr>
        </thead>
        <tbody>
          {ownRates(rates.data).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? ''}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct"><Fig v={r.pct} /></td>
              <td data-testid="rate-version">{r.version ?? 1}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    save.reset();
                    withdraw.reset();
                    withdraw.mutate({ grade: r.grade, from: r.from });
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

// The rate import box: lines of grade,rate,from,to. Every line is checked first; one refused line
// sets nothing. The count of rates set is cleared when the box changes or is submitted again.
function RateImport({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const run = useMutation({
    mutationFn: (t: string) => importRates(sheetId, t, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  return (
    <form
      data-testid="import-rates-box"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          run.reset();
          return run.mutateAsync(text);
        });
      }}
    >
      <label>
        Import rates (grade,rate,from,to per line){' '}
        <textarea
          data-testid="import-rates"
          rows={3}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="import-rates-submit" disabled={run.isPending}>
        Import rates
      </button>
      {run.isSuccess && (
        <span>
          {' '}
          Rates set: <span data-testid="import-rates-set">{run.data.set}</span>
        </span>
      )}
      {run.isError && (
        <span data-testid="import-rates-error" role="alert">
          Nothing was set: every line needs a grade of A, B or C, a percent of 0.00 or more, below 1000,
          with up to two decimals, a valid from-date if any, and a to-date (if any) not before the from-date.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 5, Component: Rates });
