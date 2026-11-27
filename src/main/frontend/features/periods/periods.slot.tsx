import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { useLate, useRates } from '../rates/useRates';
import { useSettings } from '../access/useAccess';
import { periodClaimsCount, periodDueTotal, periodsKey, usePeriods, type PeriodView } from './usePeriods';

type Fields = { name: string; from: string; to: string; cap: string };
const EMPTY: Fields = { name: '', from: '', to: '', cap: '' };
const CAP = /^\d+$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's periods, each with its due-total (the due of the counting claims dated in it, or for a
// closed or soft-closed period the one fixed then), whether it is closed (yes, soft or no), buttons that close
// and reopen it, whether a steward has locked it (yes or no) with buttons that lock and unlock it, and a form that adds one. A period whose name is taken, whose to-date is before its from-date, or which
// overlaps another is refused by the server and shown as the form's error.
function Periods({ sheetId, user }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId);
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const queryClient = useQueryClient();

  const save = useSingleFlightMutation({
    mutationFn: (f: Fields) => {
      if (f.name === '' || !DATE.test(f.to) || (f.from !== '' && !DATE.test(f.from)) || (f.from !== '' && f.to < f.from) ||
        (f.cap !== '' && (!CAP.test(f.cap) || Number(f.cap) < 1))) {
        return Promise.reject(new Error('invalid period'));
      }
      // A blank from-date takes the sheet's today.
      return postJson<PeriodView>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, {
        name: f.name,
        from: f.from || null,
        to: f.to,
        // A blank cap: no cap on a person's open claims in the period.
        cap: f.cap === '' ? null : Number(f.cap),
        user,
      });
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });

  const change = (key: keyof Fields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields({ ...fields, [key]: e.target.value });
    save.reset();
  };

  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const dueTotal = (p: PeriodView) =>
    periodDueTotal(p, people.data, claims.data, rates.data, floor, late);

  return (
    <section data-testid="periods-panel">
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
            <th>Claim cap</th>
            <th>Locked</th>
            <th>Claims</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <PeriodRow key={p.id} sheetId={sheetId} user={user} period={p} dueTotal={dueTotal(p)}
              claimsCount={periodClaimsCount(p, claims.data)} />
          ))}
        </tbody>
      </table>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ name: fields.name.trim(), from: fields.from.trim(), to: fields.to.trim(), cap: fields.cap.trim() });
        }}
      >
        <label>
          Name <input data-testid="period-form-name" value={fields.name} onChange={change('name')} />
        </label>{' '}
        <label>
          From <input type="date" data-testid="period-form-from" value={fields.from} onChange={change('from')} />
        </label>{' '}
        <label>
          To <input type="date" data-testid="period-form-to" value={fields.to} onChange={change('to')} />
        </label>{' '}
        <label>
          Claim cap{' '}
          <input data-testid="period-form-cap" inputMode="numeric" value={fields.cap} onChange={change('cap')} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <p role="alert" data-testid="period-form-error">
            A period needs a name not already used on the sheet, a to-date not before its from-date, and
            dates that do not overlap another period; a claim cap, if given, is a whole number above 0.
          </p>
        )}
      </form>
      <GeneratePeriods sheetId={sheetId} user={user} />
      <Rollover sheetId={sheetId} user={user} />
    </section>
  );
}

type GenerateFields = { from: string; to: string };
const NO_DATES: GenerateFields = { from: '', to: '' };
const YEAR = /^\d{4}$/;

// Generate monthly periods: one per calendar month from the from-date's month to the to-date's month,
// each from the first to the last day of its month and named yyyy-mm. The server leaves out a month
// whose name is taken or whose days overlap a period. A blank from-date takes the sheet's today; a
// to-date before the from-date is refused (the error). A year entry and its own button generate the
// twelve months of fiscal year FY<yyyy> (from the first of the sheet's fiscal start month in that year)
// the same way; a year that is not four digits is refused. The count the last press made shows once it
// is done, and goes while the next generate runs. A second year entry and its button generate the four
// calendar quarters of that year as periods named <yyyy>-Q1 to <yyyy>-Q4, each as the period form would
// add it (the server leaves out a quarter whose name is taken or that overlaps a period).
function GeneratePeriods({ sheetId, user }: { sheetId: string; user: string }) {
  const [fields, setFields] = useState<GenerateFields>(NO_DATES);
  const [year, setYear] = useState('');
  const [quarterYear, setQuarterYear] = useState('');
  const queryClient = useQueryClient();
  const generate = useSingleFlightMutation({
    mutationFn: (f: GenerateFields) => {
      if (!DATE.test(f.to) || (f.from !== '' && !DATE.test(f.from)) || (f.from !== '' && f.to < f.from)) {
        return Promise.reject(new Error('invalid dates'));
      }
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate`, {
        from: f.from || null,
        to: f.to,
        user,
      });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const generateFy = useSingleFlightMutation({
    mutationFn: (y: string) => {
      if (!YEAR.test(y)) return Promise.reject(new Error('invalid year'));
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate-fy`, { year: y, user });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const generateQuarters = useSingleFlightMutation({
    mutationFn: (y: string) => {
      if (!YEAR.test(y)) return Promise.reject(new Error('invalid year'));
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate-quarters`, {
        year: y,
        user,
      });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  const resetAll = () => {
    generate.reset();
    generateFy.reset();
    generateQuarters.reset();
  };
  const change = (key: keyof GenerateFields) => (e: React.ChangeEvent<HTMLInputElement>) => {
    setFields({ ...fields, [key]: e.target.value });
    resetAll();
  };
  const made = generate.isSuccess
    ? generate.data.made
    : generateFy.isSuccess
      ? generateFy.data.made
      : generateQuarters.isSuccess
        ? generateQuarters.data.made
        : null;
  return (
    <form
      data-testid="period-generate-form"
      onSubmit={(e) => {
        e.preventDefault();
        resetAll();
        generate.mutate({ from: fields.from.trim(), to: fields.to.trim() });
      }}
    >
      <label>
        From <input type="date" data-testid="period-generate-from" value={fields.from} onChange={change('from')} />
      </label>{' '}
      <label>
        To <input type="date" data-testid="period-generate-to" value={fields.to} onChange={change('to')} />
      </label>{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
        Generate monthly periods
      </button>{' '}
      <label>
        Fiscal year FY
        <input
          data-testid="period-generate-fy-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            resetAll();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="period-generate-fy"
        disabled={generateFy.isPending}
        onClick={() => {
          resetAll();
          generateFy.mutate(year.trim());
        }}
      >
        Generate fiscal year
      </button>{' '}
      <label>
        Quarters of
        <input
          data-testid="period-generate-quarters-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={quarterYear}
          onChange={(e) => {
            setQuarterYear(e.target.value);
            resetAll();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="period-generate-quarters"
        disabled={generateQuarters.isPending}
        onClick={() => {
          resetAll();
          generateQuarters.mutate(quarterYear.trim());
        }}
      >
        Generate quarters
      </button>
      {made !== null && (
        <p>
          Made <span data-testid="period-generated">{made}</span>.
        </p>
      )}
      {generate.isError && (
        <p role="alert" data-testid="period-generate-error">
          Nothing was made: the to-date cannot be before the from-date.
        </p>
      )}
      {generateFy.isError && (
        <p role="alert" data-testid="period-generate-error">
          Nothing was made: a fiscal year is named by a four-digit year.
        </p>
      )}
      {generateQuarters.isError && (
        <p role="alert" data-testid="period-generate-error">
          Nothing was made: quarters are generated for a four-digit year.
        </p>
      )}
    </form>
  );
}

// Roll a fiscal year over (a steward only): a year entry and a button. The server generates the next
// fiscal year's twelve periods as the fiscal year generator does, and adds each person's open figure at
// the end of the old year's last period to their opening balance for the new year's first period. A year
// that is not four digits, a year with no periods, or a user who is not a steward is refused (the error).
// The count of periods made shows once it is done, and goes while the next rollover runs.
// The undo button takes the sheet's last rollover back (its generated periods and the opening balances it
// set); the server refuses it on a later day, for anyone but the steward who made it, or once a claim
// belongs to one of its periods (shown as the same error).
function Rollover({ sheetId, user }: { sheetId: string; user: string }) {
  const [year, setYear] = useState('');
  const queryClient = useQueryClient();
  const undo = useSingleFlightMutation({
    mutationFn: () =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/rollover/undo`, { user }),
    onSettled: () => {
      // Undoing removes periods and takes opening balances back: every figure on the sheet may change.
      void queryClient.invalidateQueries();
    },
  });
  const rollover = useSingleFlightMutation({
    mutationFn: (y: string) => {
      if (!YEAR.test(y)) return Promise.reject(new Error('invalid year'));
      return postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/rollover`, { year: y, user });
    },
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
  });
  return (
    <div data-testid="rollover-panel">
      <label>
        Roll over fiscal year FY
        <input
          data-testid="rollover-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            rollover.reset();
            undo.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="rollover"
        disabled={rollover.isPending}
        onClick={() => {
          rollover.reset();
          undo.reset();
          rollover.mutate(year.trim());
        }}
      >
        Roll over
      </button>{' '}
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending}
        onClick={() => {
          rollover.reset();
          undo.reset();
          undo.mutate();
        }}
      >
        Undo last rollover
      </button>
      {rollover.isSuccess && (
        <p>
          Rolled over: made <span data-testid="rollover-made">{rollover.data.made}</span> periods.
        </p>
      )}
      {rollover.isError && (
        <p role="alert" data-testid="rollover-error">
          Nothing was rolled over: only a steward may roll over a four-digit fiscal year that has periods.
        </p>
      )}
      {undo.isError && (
        <p role="alert" data-testid="rollover-error">
          Nothing was undone: only the steward who made the last rollover may undo it, on the same day, while
          no claim belongs to a period it generated.
        </p>
      )}
    </div>
  );
}

// One period's row. Closing it is refused by the server (shown as the row's error) when it is
// already closed, and soft-closing it when it is closed or soft-closed (a soft-closed period's figures
// are fixed, but its claims can still change; closing it fixes them afresh); reopening it when it is not closed or the user is not a steward. The error goes as
// soon as the next action on the row is taken.
function PeriodRow({
  sheetId,
  user,
  period: p,
  dueTotal,
  claimsCount,
}: { sheetId: string; user: string; period: PeriodView; dueTotal: string; claimsCount: number }) {
  const queryClient = useQueryClient();
  const close = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PeriodView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(p.name)}/close`,
        { user },
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const softClose = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PeriodView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(p.name)}/soft-close`,
        { user },
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const reopen = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PeriodView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(p.name)}/reopen`,
        { user },
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const lock = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PeriodView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(p.name)}/lock`,
        { user },
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const unlock = useSingleFlightMutation({
    mutationFn: () =>
      postJson<PeriodView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(p.name)}/unlock`,
        { user },
      ),
    onSettled: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  // Clear every action's error before the next action on the row is taken.
  const resetAll = () => {
    close.reset();
    softClose.reset();
    reopen.reset();
    lock.reset();
    unlock.reset();
  };
  return (
    <tr data-testid={`period-row-${p.name}`}>
      <td data-testid="period-name">{p.name}</td>
      <td data-testid="period-from">{p.from}</td>
      <td data-testid="period-to">{p.to}</td>
      <td data-testid="period-due-total">{dueTotal}</td>
      <td data-testid="period-closed">{p.closed ? 'yes' : p.soft ? 'soft' : 'no'}</td>
      <td data-testid="period-fy">{p.fy}</td>
      <td data-testid="period-cap">{p.cap ?? ''}</td>
      <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
      <td data-testid="period-claims-count">{claimsCount}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending}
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
          disabled={softClose.isPending}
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
          disabled={reopen.isPending}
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
          disabled={lock.isPending}
          onClick={() => {
            resetAll();
            lock.mutate();
          }}
        >
          Lock
        </button>{' '}
        <button
          type="button"
          data-testid="period-unlock"
          disabled={unlock.isPending}
          onClick={() => {
            resetAll();
            unlock.mutate();
          }}
        >
          Unlock
        </button>
        {(close.isError || softClose.isError || reopen.isError || lock.isError || unlock.isError) && (
          <p role="alert" data-testid="period-error">
            {lock.isError
              ? p.locked
                ? 'This period is already locked.'
                : 'Only a steward may lock a period.'
              : unlock.isError
              ? !p.locked
                ? 'This period is not locked.'
                : 'Only a steward may unlock a period.'
              : softClose.isError
              ? p.closed || p.soft
                ? 'This period is already closed.'
                : 'Your role may not close a period on this sheet.'
              : close.isError
              ? p.closed
                ? 'This period is already closed.'
                : 'Your role may not close a period on this sheet.'
              : !p.closed && !p.soft
                ? 'This period is not closed.'
                : p.locked
                ? 'This period is locked: unlock it before reopening it.'
                : 'Your role may not reopen a period on this sheet.'}
          </p>
        )}
      </td>
    </tr>
  );
}

export const contribution = SheetBody.fill({ order: 7, Component: Periods });
