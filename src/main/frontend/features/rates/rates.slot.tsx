import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useSheetGrades } from '../grades/grades';
import type { Grade } from '../people/people';
import { dueKey } from '../due/due';
import { sheetKey } from '../session/session';
import { PCT, ratesKey, ratesPath, useRates, validDate } from './rates';
import type { Rate } from './rates';

/** The sheet's rates, the one in force on today for each grade, and a form to set one. */
function Rates({ user, sheet }: { user: string; sheet: string }) {
  const grades = useSheetGrades(sheet);
  const rates = useRates(sheet);
  const queryClient = useQueryClient();
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

  const [previewGrade, setPreviewGrade] = useState<Grade>('A');
  const [previewPct, setPreviewPct] = useState('');
  const [previewResult, setPreviewResult] = useState<{ count: number; diff: string } | null>(null);
  const [previewError, setPreviewError] = useState('');
  const preview = useMutation({
    mutationFn: (q: { grade: Grade; pct: string }) =>
      getJson<{ count: number; diff: string }>(
        `/api/sheets/${encodeURIComponent(sheet)}/due/preview?grade=${q.grade}&pct=${encodeURIComponent(q.pct)}`,
      ),
    onSuccess: (r) => setPreviewResult(r),
    onError: () => setPreviewError('That preview could not be made.'),
  });
  const runPreview = (e: FormEvent) => {
    e.preventDefault();
    setPreviewError('');
    setPreviewResult(null);
    const p = previewPct.trim();
    if (!PCT.test(p)) {
      setPreviewError('Type a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    preview.mutate({ grade: previewGrade, pct: p });
  };

  const list = rates.data?.rates ?? [];
  const current = rates.data?.current ?? {};
  const calendar = rates.data?.calendar ?? {};
  const months = Object.keys(Object.values(calendar)[0] ?? {});

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { grade: Grade; pct: string; from: string | null; to: string | null }) =>
      putJson<Rate>(`${ratesPath(sheet)}/${body.grade}`, { user, pct: body.pct, from: body.from, to: body.to }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ratesKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setPct('');
      setFrom('');
      setTo('');
    },
    onError: () => setError('That rate could not be set.'),
  });

  const withdrawOnce = useSubmitOnce();
  const withdraw = useMutation({
    onSettled: withdrawOnce.release,
    mutationFn: (r: Rate) =>
      postJson<void>(`${ratesPath(sheet)}/${r.grade}/${r.from ?? 'start'}/withdraw`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: sheetKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: () => setError('That rate could not be withdrawn: only a steward may withdraw a rate.'),
  });
  const withdrawRate = (r: Rate) => {
    setError('');
    if (!withdrawOnce.take()) return;
    withdraw.mutate(r);
  };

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
    const t = to.trim();
    if (t !== '' && !validDate(t)) {
      setError('Type the to-date as YYYY-MM-DD, or leave it blank for no end.');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('The to-date cannot be before the from-date.');
      return;
    }
    if (!once.take()) return;
    save.mutate({ grade, pct: p, from: f === '' ? null : f, to: t === '' ? null : t });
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
        <label>
          To{' '}
          <input
            data-testid="rate-form-to"
            placeholder="YYYY-MM-DD (blank: no end)"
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
          <p role="alert" data-testid="rate-form-error">
            {error}
          </p>
        )}
      </form>
      <form onSubmit={runPreview} data-testid="rate-preview-form">
        <label>
          Preview grade{' '}
          <select
            data-testid="rate-preview-grade"
            value={previewGrade}
            onChange={(e) => {
              setPreviewGrade(e.target.value as Grade);
              setPreviewError('');
              setPreviewResult(null); // a changed form no longer matches the preview shown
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
          Candidate rate %{' '}
          <input
            data-testid="rate-preview-pct"
            placeholder="0.00"
            value={previewPct}
            onChange={(e) => {
              setPreviewPct(e.target.value);
              setPreviewError('');
              setPreviewResult(null); // a changed form no longer matches the preview shown
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-preview" disabled={preview.isPending}>
          Preview
        </button>
        {previewResult && (
          <span>
            {' '}Claims changed: <span data-testid="rate-preview-count">{previewResult.count}</span>, difference:{' '}
            <span data-testid="rate-preview-diff">{previewResult.diff}</span>
          </span>
        )}
        {previewError && (
          <p role="alert" data-testid="rate-preview-error">
            {previewError}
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
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{rates.data ? (current[g] ?? 'n/a') : ''}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-calendar">
        <thead>
          <tr>
            <th>Grade</th>
            {months.map((m) => (
              <th key={m}>{m}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {grades.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              {months.map((m) => (
                <td key={m} data-testid={`rate-month-${g}-${m}`}>
                  {calendar[g]?.[m] ?? 'n/a'}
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
          {list.map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{r.pct}</td>
              <td data-testid="rate-version">{r.version}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => withdrawRate(r)}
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

export const contribution = SheetPanels.fill({ order: 5, Component: Rates });
