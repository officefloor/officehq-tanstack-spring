import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { dueKey, useDues } from '../due/due';
import { validDate } from '../rates/rates';
import { poolsKey } from '../pools/pools';
import { periodsKey, periodsPath, usePeriods } from './periods';
import type { Period } from './periods';

type PeriodAction = 'close' | 'soft-close' | 'reopen' | 'lock' | 'unlock';

/** The sheet's periods with each one's due-total, and a form to add one. */
function Periods({ user, sheet }: { user: string; sheet: string }) {
  const periods = usePeriods(sheet);
  const dues = useDues(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [cap, setCap] = useState('');
  const [error, setError] = useState('');

  const [rowErrors, setRowErrors] = useState<Record<string, string>>({});

  const act = useMutation({
    mutationFn: ({ name, action }: { name: string; action: PeriodAction }) =>
      postJson<Period>(`${periodsPath(sheet)}/${encodeURIComponent(name)}/${action}`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        // closing fixes the pool members' cuts for the period; reopening makes them live again
        queryClient.invalidateQueries({ queryKey: poolsKey(sheet) }),
      ]);
    },
    onError: (_e, { name, action }) =>
      setRowErrors((errs) => ({
        ...errs,
        [name]:
          action === 'close'
            ? 'That period cannot be closed now.'
            : action === 'soft-close'
              ? 'That period cannot be soft-closed: it is already closed, or your role may not close it.'
              : action === 'lock'
                ? 'That period cannot be locked: it is already locked, or only a steward may lock it.'
                : action === 'unlock'
                  ? 'That period cannot be unlocked: it is not locked, or only a steward may unlock it.'
                  : 'That period cannot be reopened: it is not closed, it is locked, or your role may not reopen it.',
      })),
  });

  const periodAction = (name: string, action: PeriodAction) => {
    setRowErrors((errs) => {
      const { [name]: _gone, ...rest } = errs;
      return rest;
    });
    act.mutate({ name, action });
  };

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; from: string | null; to: string; cap: number | null }) =>
      postJson<Period>(periodsPath(sheet), { user, ...body }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setName('');
      setFrom('');
      setTo('');
      setCap('');
    },
    onError: () =>
      setError('That period could not be added: its name is taken, it overlaps another period, or its claim cap is not a whole number of at least 1.'),
  });

  const [genFrom, setGenFrom] = useState('');
  const [genTo, setGenTo] = useState('');
  const [generated, setGenerated] = useState('');
  const [genError, setGenError] = useState('');
  const genOnce = useSubmitOnce();
  const generate = useMutation({
    onSettled: genOnce.release,
    mutationFn: (body: { from: string | null; to: string }) =>
      postJson<{ made: number }>(`${periodsPath(sheet)}/generate`, { user, ...body }),
    onSuccess: async (r) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setGenerated(String(r.made));
    },
    onError: () => setGenError('The periods could not be generated: the to-date is before the from-date.'),
  });

  const [fyYear, setFyYear] = useState('');
  const fyOnce = useSubmitOnce();
  const generateFy = useMutation({
    onSettled: fyOnce.release,
    mutationFn: (body: { year: string }) =>
      postJson<{ made: number }>(`${periodsPath(sheet)}/generate-fy`, { user, ...body }),
    onSuccess: async (r) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setGenerated(String(r.made));
    },
    onError: () => setGenError('The fiscal year\'s periods could not be generated.'),
  });

  const submitGenerateFy = (e: FormEvent) => {
    e.preventDefault();
    setGenError('');
    setGenerated('');
    const y = fyYear.trim();
    if (!/^\d{4}$/.test(y)) {
      setGenError('Type the fiscal year as yyyy.');
      return;
    }
    if (!fyOnce.take()) return;
    generateFy.mutate({ year: y });
  };

  const [qYear, setQYear] = useState('');
  const qOnce = useSubmitOnce();
  const generateQuarters = useMutation({
    onSettled: qOnce.release,
    mutationFn: (body: { year: string }) =>
      postJson<{ made: number }>(`${periodsPath(sheet)}/generate-quarters`, { user, ...body }),
    onSuccess: async (r) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: periodsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      setGenerated(String(r.made));
    },
    onError: () => setGenError('The year\'s quarters could not be generated.'),
  });

  const submitGenerateQuarters = (e: FormEvent) => {
    e.preventDefault();
    setGenError('');
    setGenerated('');
    const y = qYear.trim();
    if (!/^\d{4}$/.test(y)) {
      setGenError('Type the year as yyyy.');
      return;
    }
    if (!qOnce.take()) return;
    generateQuarters.mutate({ year: y });
  };

  const submitGenerate = (e: FormEvent) => {
    e.preventDefault();
    setGenError('');
    setGenerated('');
    const f = genFrom.trim() === '' ? undefined : genFrom.trim();
    const t = genTo.trim();
    if ((f !== undefined && !validDate(f)) || !validDate(t)) {
      setGenError('Type the dates as YYYY-MM-DD.');
      return;
    }
    if (f !== undefined && t < f) {
      setGenError('The to-date cannot be before the from-date.');
      return;
    }
    if (!genOnce.take()) return;
    generate.mutate({ from: f ?? null, to: t });
  };

  const genField = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setGenError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '' || /\s/.test(n)) {
      setError('Type a name for the period, with no spaces.');
      return;
    }
    const f = from.trim() === '' ? undefined : from.trim();
    const t = to.trim();
    if ((f !== undefined && !validDate(f)) || !validDate(t)) {
      setError('Type the dates as YYYY-MM-DD.');
      return;
    }
    if (f !== undefined && t < f) {
      setError('The to-date cannot be before the from-date.');
      return;
    }
    const c = cap.trim();
    if (c !== '' && !/^\d+$/.test(c)) {
      setError('Type the claim cap as a whole number, or leave it blank for none.');
      return;
    }
    if (c !== '' && Number(c) < 1) {
      setError('The claim cap must be at least 1, or blank for none.');
      return;
    }
    if (!once.take()) return;
    add.mutate({ name: n, from: f ?? null, to: t, cap: c === '' ? null : Number(c) });
  };

  const field = (set: (v: string) => void) => (e: { target: { value: string } }) => {
    set(e.target.value);
    setError('');
  };

  return (
    <section data-testid="periods-panel">
      <h2>Periods</h2>
      <form onSubmit={submit} data-testid="period-form">
        <label>
          Name <input data-testid="period-form-name" value={name} onChange={field(setName)} />
        </label>{' '}
        <label>
          From{' '}
          <input data-testid="period-form-from" placeholder="YYYY-MM-DD (blank: today)" value={from} onChange={field(setFrom)} />
        </label>{' '}
        <label>
          To <input data-testid="period-form-to" placeholder="YYYY-MM-DD" value={to} onChange={field(setTo)} />
        </label>{' '}
        <label>
          Claim cap{' '}
          <input data-testid="period-form-cap" placeholder="blank: none" value={cap} onChange={field(setCap)} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={add.isPending}>
          Add period
        </button>
        {error && (
          <p role="alert" data-testid="period-form-error">
            {error}
          </p>
        )}
      </form>
      <form onSubmit={submitGenerate} data-testid="period-generate-form">
        <label>
          From{' '}
          <input
            data-testid="period-generate-from"
            placeholder="YYYY-MM-DD (blank: today)"
            value={genFrom}
            onChange={genField(setGenFrom)}
          />
        </label>{' '}
        <label>
          To <input data-testid="period-generate-to" placeholder="YYYY-MM-DD" value={genTo} onChange={genField(setGenTo)} />
        </label>{' '}
        <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
          Generate monthly periods
        </button>{' '}
        Made: <span data-testid="period-generated">{generated}</span>
        {genError && (
          <p role="alert" data-testid="period-generate-error">
            {genError}
          </p>
        )}
      </form>
      <form onSubmit={submitGenerateFy} data-testid="period-generate-fy-form">
        <label>
          Fiscal year{' '}
          <input
            data-testid="period-generate-fy-year"
            placeholder="yyyy"
            value={fyYear}
            onChange={genField(setFyYear)}
          />
        </label>{' '}
        <button type="submit" data-testid="period-generate-fy" disabled={generateFy.isPending}>
          Generate fiscal year
        </button>
      </form>
      <form onSubmit={submitGenerateQuarters} data-testid="period-generate-quarters-form">
        <label>
          Year{' '}
          <input
            data-testid="period-generate-quarters-year"
            placeholder="yyyy"
            value={qYear}
            onChange={genField(setQYear)}
          />
        </label>{' '}
        <button type="submit" data-testid="period-generate-quarters" disabled={generateQuarters.isPending}>
          Generate quarters
        </button>
      </form>
      {periods.isError && <p role="alert" data-testid="periods-error">The periods could not be loaded.</p>}
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th>Fiscal year</th>
            <th>Claim cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">{dues.data?.periods?.[p.name] ?? ''}</td>
              <td data-testid="period-closed">{p.closed ? 'yes' : p.softClosed ? 'soft' : 'no'}</td>
              <td data-testid="period-fy">{p.fy}</td>
              <td data-testid="period-cap">{p.cap ?? ''}</td>
              <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
              <td data-testid="period-claims-count">{dues.data?.periodClaims?.[p.name] ?? ''}</td>
              <td>
                <button
                  type="button"
                  data-testid="period-close"
                  disabled={p.closed || (act.isPending && act.variables?.name === p.name)}
                  onClick={() => periodAction(p.name, 'close')}
                >
                  Close
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-soft-close"
                  disabled={act.isPending && act.variables?.name === p.name}
                  onClick={() => periodAction(p.name, 'soft-close')}
                >
                  Soft-close
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-reopen"
                  disabled={act.isPending && act.variables?.name === p.name}
                  onClick={() => periodAction(p.name, 'reopen')}
                >
                  Reopen
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-lock"
                  disabled={act.isPending && act.variables?.name === p.name}
                  onClick={() => periodAction(p.name, 'lock')}
                >
                  Lock
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-unlock"
                  disabled={act.isPending && act.variables?.name === p.name}
                  onClick={() => periodAction(p.name, 'unlock')}
                >
                  Unlock
                </button>
                {rowErrors[p.name] && (
                  <p role="alert" data-testid="period-error">
                    {rowErrors[p.name]}
                  </p>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 7, Component: Periods });
