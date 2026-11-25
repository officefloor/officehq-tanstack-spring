import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import { fromCents, useRates } from '../rates/rates';
import { useFloorCents, useLateTerms } from '../settings/settings';
import { useClaims } from '../claims/claims';
import { importOpenings, rolloverYear, undoRollover, addPeriod, generatePeriods, generateFiscalYear, generateQuarters, closePeriod, softClosePeriod, reopenPeriod, lockPeriod, periodDueCents, periodClaimsCount, periodsKey, usePeriods, type Period, type PeriodInput, type GenerateInput, type OpeningsResult } from './periods';
import { useSheetToday } from '../sheet/sheet';

const EMPTY: PeriodInput = { name: '', from: '', to: '', cap: '' };

// The sheet's periods: one form adds a period (a name unique on the sheet, a from and to date,
// both inclusive, overlapping no other). The table shows each period with its due-total: the due
// of the counted (OPEN and SETTLED) claims dated in it, a claim with no figure skipped — or, once
// the period is closed, the total fixed when it was closed.
function Periods({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const today = useSheetToday();
  const lateTerms = useLateTerms(sheetId);
  const [form, setForm] = useState<PeriodInput>(EMPTY);

  const save = useMutation({
    mutationFn: (p: PeriodInput) => addPeriod(sheetId, p, user),
    onSuccess: async () => {
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  const [gen, setGen] = useState<GenerateInput>({ from: '', to: '' });
  const [fyYear, setFyYear] = useState('');
  const [qYear, setQYear] = useState('');
  // The generate buttons share the count shown and the error: either press clears the other's.
  const generate = useMutation({
    mutationFn: (g: GenerateInput | { year: string } | { quarters: string }) =>
      'quarters' in g ? generateQuarters(sheetId, g.quarters, user)
        : 'year' in g ? generateFiscalYear(sheetId, g.year, user) : generatePeriods(sheetId, g, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const changeGen = (patch: Partial<GenerateInput>) => {
    setGen((g) => ({ ...g, ...patch }));
    generate.reset();
  };

  const change = (patch: Partial<PeriodInput>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          // The server refuses a blank name, a name already on the sheet, a from-date after the
          // to-date, or a period overlapping another; each shows the form's error.
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(form);
          });
        }}
      >
        <label>
          Name{' '}
          <input data-testid="period-form-name" value={form.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          From{' '}
          <input data-testid="period-form-from" type="date" value={form.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To{' '}
          <input data-testid="period-form-to" type="date" value={form.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <label>
          Cap{' '}
          <input data-testid="period-form-cap" inputMode="numeric" value={form.cap} onChange={(e) => change({ cap: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <span data-testid="period-form-error" role="alert">
            A period needs a name not already on the sheet, a to-date on or after its from-date, no overlap with another period, and a cap that is blank or a whole number of at least 1.
          </span>
        )}
      </form>
      <form
        data-testid="period-generate-form"
        onSubmit={(e) => {
          e.preventDefault();
          // One period per calendar month, named yyyy-mm; a month already named or overlapping a
          // period is left out. The server refuses a to-date before the from-date.
          generate.reset();
          generate.mutate(gen);
        }}
      >
        <label>
          Generate from{' '}
          <input data-testid="period-generate-from" type="date" value={gen.from} onChange={(e) => changeGen({ from: e.target.value })} />
        </label>{' '}
        <label>
          to{' '}
          <input data-testid="period-generate-to" type="date" value={gen.to} onChange={(e) => changeGen({ to: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
          Generate monthly periods
        </button>{' '}
        <label>
          Fiscal year{' '}
          <input
            data-testid="period-generate-fy-year"
            inputMode="numeric"
            placeholder="yyyy"
            value={fyYear}
            onChange={(e) => {
              setFyYear(e.target.value);
              generate.reset();
            }}
          />
        </label>{' '}
        <button
          type="button"
          data-testid="period-generate-fy"
          disabled={generate.isPending}
          onClick={() => {
            generate.reset();
            generate.mutate({ year: fyYear });
          }}
        >
          Generate fiscal year
        </button>{' '}
        <label>
          Quarters of year{' '}
          <input
            data-testid="period-generate-quarters-year"
            inputMode="numeric"
            placeholder="yyyy"
            value={qYear}
            onChange={(e) => {
              setQYear(e.target.value);
              generate.reset();
            }}
          />
        </label>{' '}
        <button
          type="button"
          data-testid="period-generate-quarters"
          disabled={generate.isPending}
          onClick={() => {
            generate.reset();
            generate.mutate({ quarters: qYear });
          }}
        >
          Generate quarters
        </button>{' '}
        Made: <span data-testid="period-generated">{generate.isSuccess ? String(generate.data.count) : ''}</span>
        {generate.isError && (
          <span data-testid="period-generate-error" role="alert">
            The to-date must be on or after the from-date, and a fiscal year or a quarters year is a year like 2026.
          </span>
        )}
      </form>
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th>Fiscal year</th>
            <th>Cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <PeriodRow
              key={p.id}
              sheetId={sheetId}
              period={p}
              dueTotal={periodDueCents(p, claims, people, rates, floor, lateTerms, today)}
              claimsCount={periodClaimsCount(p, claims)}
            />
          ))}
        </tbody>
      </table>
      <ImportOpenings sheetId={sheetId} />
      <Rollover sheetId={sheetId} />
    </section>
  );
}

// One period: its values, whether it is closed, and the buttons that close and reopen it. The
// server refuses closing a period already closed, reopening one not closed, and either by a role the
// sheet's permission matrix does not allow; the row shows the error until the next action on it.
function PeriodRow({ sheetId, period: p, dueTotal, claimsCount }: { sheetId: string; period: Period; dueTotal: bigint; claimsCount: number }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const close = useMutation({
    mutationFn: () => closePeriod(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const softClose = useMutation({
    mutationFn: () => softClosePeriod(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const reopen = useMutation({
    mutationFn: () => reopenPeriod(sheetId, p.id, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const lock = useMutation({
    mutationFn: (on: boolean) => lockPeriod(sheetId, p.id, on, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const pending = close.isPending || softClose.isPending || reopen.isPending || lock.isPending;
  const resetAll = () => {
    close.reset();
    softClose.reset();
    reopen.reset();
    lock.reset();
  };

  return (
    <tr data-testid={`period-row-${p.name}`}>
      <td data-testid="period-name">{p.name}</td>
      <td data-testid="period-from">{p.from}</td>
      <td data-testid="period-to">{p.to}</td>
      <td data-testid="period-due-total"><Fig v={fromCents(dueTotal)} /></td>
      <td data-testid="period-closed">{p.closed ? 'yes' : p.soft ? 'soft' : 'no'}</td>
      <td data-testid="period-fy">{p.fy}</td>
      <td data-testid="period-cap"><Fig v={p.cap ?? ''} /></td>
      <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
      <td data-testid="period-claims-count">{claimsCount}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={pending}
          onClick={() => {
            resetAll();
            close.mutate();
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-soft-close"
          disabled={pending}
          onClick={() => {
            resetAll();
            softClose.mutate();
          }}
        >
          Soft close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={pending}
          onClick={() => {
            resetAll();
            reopen.mutate();
          }}
        >
          Reopen
        </button>{' '}
        <button
          type="button"
          data-testid="period-lock"
          disabled={pending}
          onClick={() => {
            resetAll();
            lock.mutate(true);
          }}
        >
          Lock
        </button>{' '}
        <button
          type="button"
          data-testid="period-unlock"
          disabled={pending}
          onClick={() => {
            resetAll();
            lock.mutate(false);
          }}
        >
          Unlock
        </button>
        {close.isError && (
          <span data-testid="period-error" role="alert">
            The period is already closed, or your role may not close a period.
          </span>
        )}
        {softClose.isError && (
          <span data-testid="period-error" role="alert">
            The period is already closed or soft-closed, or your role may not close a period.
          </span>
        )}
        {reopen.isError && (
          <span data-testid="period-error" role="alert">
            Only a closed or soft-closed period that is not locked can be reopened, by a role allowed to reopen (by default a steward).
          </span>
        )}
        {lock.isError && (
          <span data-testid="period-error" role="alert">
            Only a steward may lock or unlock a period; a locked period cannot be locked again, nor an unlocked one unlocked.
          </span>
        )}
      </td>
    </tr>
  );
}

// The openings box: lines of name,period,amount — a person on the sheet (by name or alias), a period
// on the sheet and an amount of two decimals, 0.00 or more. The server checks every line first: one
// bad line refuses the whole paste, showing the box's error. Each line adds its amount to the
// person's carried figure for the period. Shows how many lines went through; cleared while it runs.
function ImportOpenings({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const run = useMutation({
    mutationFn: (t: string) => importOpenings(sheetId, t, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  const result: OpeningsResult | undefined = run.isSuccess ? run.data : undefined;
  return (
    <form
      data-testid="opening-import-box"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          run.reset();
          return run.mutateAsync(text);
        });
      }}
    >
      <label>
        Opening balances (name,period,amount per line){' '}
        <textarea
          data-testid="opening-import"
          rows={3}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="opening-import-submit" disabled={run.isPending}>
        Paste openings
      </button>
      {result && (
        <>
          {' Lines through: '}
          <span data-testid="opening-import-done">{result.added}</span>
        </>
      )}
      {run.isError && (
        <span data-testid="opening-error" role="alert">
          Nothing was pasted: every line needs a person on the sheet (by name or alias), a period on
          the sheet and an amount of two decimals, 0.00 or more.
        </span>
      )}
    </form>
  );
}

// The year-end rollover: a steward enters a fiscal year (the calendar year its first day falls in);
// the next fiscal year's periods are generated and each person's open figure at the old year's end
// is added to their carried figure for the new year's first period. Shows how many periods were
// made; cleared while it runs. The server refuses anyone but a steward and a year with no periods.
// The undo button takes back the sheet's last rollover (its periods and the openings it set); the
// server refuses anyone but the steward who made it, a later sheet-today, and a rollover a claim
// now belongs to. Either refusal shows in the one error.
function Rollover({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const [year, setYear] = useState('');
  const run = useMutation({
    mutationFn: (y: string) => rolloverYear(sheetId, y, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const undo = useMutation({
    mutationFn: () => undoRollover(sheetId, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const submitOnce = useSubmitOnce();
  return (
    <form
      data-testid="rollover-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          run.reset();
          undo.reset();
          return run.mutateAsync(year);
        });
      }}
    >
      <label>
        Roll over fiscal year{' '}
        <input
          data-testid="rollover-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            run.reset();
            undo.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rollover" disabled={run.isPending}>
        Roll year over
      </button>{' '}
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending}
        onClick={() => {
          run.reset();
          undo.reset();
          undo.mutate();
        }}
      >
        Undo last rollover
      </button>{' '}
      Periods made: <span data-testid="rollover-made">{run.isSuccess ? String(run.data.made) : ''}</span>
      {run.isError && (
        <span data-testid="rollover-error" role="alert">
          Only a steward may roll a year over, and the year must be a year like 2026 with periods on the sheet.
        </span>
      )}
      {undo.isError && (
        <span data-testid="rollover-error" role="alert">
          Only the steward who made the last rollover may undo it, on the same day, while no claim belongs to a
          period it made.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 6, Component: Periods });
