import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { useClaims } from '../claims/claims';
import { usePeople } from '../people/people';
import { useRates } from '../rates/rates';
import { useFiscalStartMonth, useFloor, useLate } from '../settings/settings';
import { fiscalYearOf, periodClaimsCount, periodDueTotal, periodsKey, usePeriods, type Period } from './periods';
import { useFigures } from '../locale/locale';

const NAME = /^[A-Za-z0-9._-]{1,100}$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const YEAR = /^\d{4}$/;

type Fields = { name: string; from: string; to: string; cap: string };
const EMPTY: Fields = { name: '', from: '', to: '', cap: '' };
const CAP = /^0*[1-9]\d{0,8}$/;

// The sheet's periods, each with its due-total — the due figures of the counted claims whose date
// falls in it, or once closed (or soft-closed) the total fixed then — whether it is closed (soft when soft-closed),
// the button that closes it, the button that soft-closes it, the button that reopens it (a steward's only, and not while locked), whether it is locked and the buttons that lock and unlock it (a steward's only), how many claims belong to it (VOID and
// DELETED left out), and the form that adds one (a blank from-date takes the sheet's today).
function Periods({ sheet }: { sheet: string }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const fiscalStart = useFiscalStartMonth(sheet);
  const [fields, setFields] = useState<Fields>(EMPTY);

  const dueTotal = (p: Period): string =>
    periodDueTotal(p, claims.data ?? [], people.data, rates.data, floor, late);

  // Closing or reopening a period (reopening is a steward's only): a refusal is shown as that period's
  // error until the next close or reopen is pressed.
  const act = useMutation({
    mutationFn: ({ p, action }: { p: Period; action: 'close' | 'soft-close' | 'reopen' | 'lock' | 'unlock' }) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheet)}/periods/${p.id}/${action}`, {}),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: periodsKey(sheet) });
    },
  });

  const submitOnce = useSubmitOnce();
  const save = useMutation({
    mutationFn: (body: Fields) => {
      if (!NAME.test(body.name) || !DATE.test(body.to) || (body.from !== '' && !DATE.test(body.from))) {
        return Promise.reject(new Error('period'));
      }
      if (body.from !== '' && body.to < body.from) return Promise.reject(new Error('period'));
      if (body.cap !== '' && !CAP.test(body.cap)) return Promise.reject(new Error('period'));
      return postJson<Period>(`/api/sheets/${encodeURIComponent(sheet)}/periods`, {
        name: body.name,
        from: body.from === '' ? null : body.from,
        to: body.to,
        cap: body.cap === '' ? null : body.cap,
      });
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await qc.invalidateQueries({ queryKey: periodsKey(sheet) });
    },
  });

  // Generating one period per calendar month between two dates (a blank from-date takes the sheet's today), or the
  // twelve of a fiscal year: shows how many were made, cleared while a new press runs; a to-date before the from-date,
  // or a year that is not four digits, is refused.
  const [gen, setGen] = useState({ from: '', to: '' });
  const [fyYear, setFyYear] = useState('');
  const [qYear, setQYear] = useState('');
  const generateOnce = useSubmitOnce();
  type GenerateRequest = { kind: 'range'; from: string; to: string } | { kind: 'fy'; year: string } | { kind: 'quarters'; year: string };
  const generate = useMutation({
    mutationFn: (body: GenerateRequest) => {
      if (body.kind === 'quarters') {
        if (!YEAR.test(body.year)) return Promise.reject(new Error('generate'));
        return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/generate-quarters`, {
          year: body.year,
        });
      }
      if (body.kind === 'fy') {
        if (!YEAR.test(body.year)) return Promise.reject(new Error('generate'));
        return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/generate-fy`, {
          year: body.year,
        });
      }
      if (!DATE.test(body.to) || (body.from !== '' && !DATE.test(body.from))) {
        return Promise.reject(new Error('generate'));
      }
      if (body.from !== '' && body.to < body.from) return Promise.reject(new Error('generate'));
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/generate`, {
        from: body.from === '' ? null : body.from,
        to: body.to,
      });
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  // Rolling a fiscal year over (a steward's only): makes the next year's twelve periods and carries each person's open
  // figure into its first; shows how many periods were made, cleared while a new press runs. A year that is not four
  // digits, a year with no periods, or anyone but a steward is refused.
  const [rollYear, setRollYear] = useState('');
  const rollOnce = useSubmitOnce();
  const roll = useMutation({
    mutationFn: (year: string) => {
      if (!YEAR.test(year)) return Promise.reject(new Error('rollover'));
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/rollover`, { year });
    },
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  // Undoing the last rollover (the steward who made it, on the same sheet-today, while no claim belongs to a period it
  // made): its periods go and its opening balances are taken back. A refusal shows as the rollover form's error.
  const undo = useMutation({
    mutationFn: () => postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/periods/rollover/undo`, {}),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  const setGenField = (key: 'from' | 'to') => (e: React.ChangeEvent<HTMLInputElement>) => {
    setGen((g) => ({ ...g, [key]: e.target.value }));
    generate.reset();
  };

  const set = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields((f) => ({ ...f, [key]: e.target.value }));
    save.reset();
  };

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th>Fiscal year</th>
            <th>Open cap</th>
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
              <td data-testid="period-due-total">{fig(dueTotal(p))}</td>
              <td data-testid="period-closed">{p.closed ? 'yes' : p.softClosed ? 'soft' : 'no'}</td>
              <td data-testid="period-fy">{fiscalYearOf(p.from, fiscalStart)}</td>
              <td data-testid="period-cap">{fig(p.cap)}</td>
              <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
              <td data-testid="period-claims-count">{periodClaimsCount(p, claims.data ?? [])}</td>
              <td>
                <button
                  type="button"
                  data-testid="period-close"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'close' });
                  }}
                >
                  Close
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-soft-close"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'soft-close' });
                  }}
                >
                  Soft close
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-reopen"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'reopen' });
                  }}
                >
                  Reopen
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-lock"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'lock' });
                  }}
                >
                  Lock
                </button>{' '}
                <button
                  type="button"
                  data-testid="period-unlock"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'unlock' });
                  }}
                >
                  Unlock
                </button>
                {act.isError && act.variables?.p.id === p.id && (
                  <span data-testid="period-error" role="alert">
                    {' '}
                    {act.error instanceof HttpError && act.error.status === 403
                      ? `Your role is not allowed to ${act.variables.action} a period.`
                      : act.variables.action === 'close'
                      ? 'This period is already closed.'
                      : act.variables.action === 'soft-close'
                      ? 'Only an open period can be soft-closed.'
                      : act.variables.action === 'lock'
                      ? 'This period is already locked.'
                      : act.variables.action === 'unlock'
                      ? 'This period is not locked.'
                      : act.variables.p.locked
                      ? 'A locked period cannot be reopened.'
                      : 'Only a closed period can be reopened.'}
                  </span>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync({ name: fields.name.trim(), from: fields.from.trim(), to: fields.to.trim(), cap: fields.cap.trim() });
          });
        }}
      >
        <input data-testid="period-form-name" placeholder="Name" value={fields.name} onChange={set('name')} />{' '}
        <input data-testid="period-form-from" placeholder="From YYYY-MM-DD (blank: today)" value={fields.from} onChange={set('from')} />{' '}
        <input data-testid="period-form-to" placeholder="To YYYY-MM-DD" value={fields.to} onChange={set('to')} />{' '}
        <input data-testid="period-form-cap" placeholder="Open claims cap per person (blank: none)" value={fields.cap} onChange={set('cap')} />{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <span data-testid="period-form-error" role="alert">
            Enter a name not already used, and dates as YYYY-MM-DD with the to-date on or after the from-date, not
            overlapping another period; a cap, if given, is a whole number of at least 1.
          </span>
        )}
      </form>
      <form
        data-testid="period-generate-form"
        onSubmit={(e) => {
          e.preventDefault();
          generateOnce(() => {
            generate.reset();
            return generate.mutateAsync({ kind: 'range', from: gen.from.trim(), to: gen.to.trim() });
          });
        }}
      >
        <input data-testid="period-generate-from" placeholder="From YYYY-MM-DD (blank: today)" value={gen.from} onChange={setGenField('from')} />{' '}
        <input data-testid="period-generate-to" placeholder="To YYYY-MM-DD" value={gen.to} onChange={setGenField('to')} />{' '}
        <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
          Generate monthly periods
        </button>{' '}
        <input
          data-testid="period-generate-fy-year"
          placeholder="Fiscal year YYYY"
          value={fyYear}
          onChange={(e) => {
            setFyYear(e.target.value);
            generate.reset();
          }}
        />{' '}
        <button
          type="button"
          data-testid="period-generate-fy"
          disabled={generate.isPending}
          onClick={() =>
            generateOnce(() => {
              generate.reset();
              return generate.mutateAsync({ kind: 'fy', year: fyYear.trim() });
            })
          }
        >
          Generate fiscal year
        </button>{' '}
        <input
          data-testid="period-generate-quarters-year"
          placeholder="Year YYYY"
          value={qYear}
          onChange={(e) => {
            setQYear(e.target.value);
            generate.reset();
          }}
        />{' '}
        <button
          type="button"
          data-testid="period-generate-quarters"
          disabled={generate.isPending}
          onClick={() =>
            generateOnce(() => {
              generate.reset();
              return generate.mutateAsync({ kind: 'quarters', year: qYear.trim() });
            })
          }
        >
          Generate quarters
        </button>
        {generate.isSuccess && (
          <>
            {' '}Made: <strong data-testid="period-generated">{generate.data.made}</strong>
          </>
        )}
        {generate.isError && (
          <span data-testid="period-generate-error" role="alert">
            {' '}
            {generate.variables?.kind === 'quarters'
              ? 'Enter a year as four digits (YYYY).'
              : generate.variables?.kind === 'fy'
              ? 'Enter a fiscal year as four digits (YYYY).'
              : 'Enter dates as YYYY-MM-DD with the to-date on or after the from-date.'}
          </span>
        )}
      </form>
      <form
        data-testid="rollover-form"
        onSubmit={(e) => {
          e.preventDefault();
          rollOnce(() => {
            roll.reset();
            undo.reset();
            return roll.mutateAsync(rollYear.trim());
          });
        }}
      >
        <input
          data-testid="rollover-year"
          placeholder="Fiscal year to roll over YYYY"
          value={rollYear}
          onChange={(e) => {
            setRollYear(e.target.value);
            roll.reset();
            undo.reset();
          }}
        />{' '}
        <button type="submit" data-testid="rollover" disabled={roll.isPending}>
          Roll year over
        </button>{' '}
        <button
          type="button"
          data-testid="rollover-undo"
          disabled={undo.isPending}
          onClick={() => {
            roll.reset();
            undo.reset();
            undo.mutate();
          }}
        >
          Undo last rollover
        </button>
        {roll.isSuccess && (
          <>
            {' '}Periods made: <strong data-testid="rollover-made">{roll.data.made}</strong>
          </>
        )}
        {roll.isError && (
          <span data-testid="rollover-error" role="alert">
            {' '}
            {roll.error instanceof HttpError && roll.error.status === 403
              ? 'Only a steward can roll the year over.'
              : roll.error instanceof HttpError && roll.error.status === 409
              ? 'That fiscal year has no periods.'
              : 'Enter a fiscal year as four digits (YYYY).'}
          </span>
        )}
        {undo.isError && (
          <span data-testid="rollover-error" role="alert">
            {' '}
            {undo.error instanceof HttpError && undo.error.status === 403
              ? 'Only the steward who rolled the year over can undo it.'
              : 'The last rollover cannot be undone: there is none, it was made on another day, or a claim now belongs to a period it made.'}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6, Component: Periods });
