import { useFigure } from '../locale/useLocale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { useRates } from '../rates/useRates';
import { fiscalYearOf, useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { periodClaimsCount, periodDueTotal, periodsKey, usePeriods } from './usePeriods';
import type { Period } from './usePeriods';
import { ExportPeriods } from './ExportPeriods';

/**
 * The sheet's periods, each with its due-total (the figures, as shown now, of the claims dated in it
 * that counted by the status each had at the end of its last day), and the form that adds one.
 */
function Periods({ sheetId, user }: { sheetId: string; user: string }) {
  const fig = useFigure();
  const periods = usePeriods(sheetId);
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, useSheetToday(sheetId));
  const fiscalStart = useSettings(sheetId).data?.fiscalStartMonth ?? 1;
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [cap, setCap] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; from: string | null; to: string | null; cap: string | null; user: string }) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
      setCap('');
    },
  });

  const dueTotal = (p: Period): string => periodDueTotal(p, claims, people, rates, floor, late);

  return (
    <section data-testid="periods">
      <h2>Periods</h2>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          // A blank name or a missing date is refused (400); a name in use, a from-date after the
          // to-date, or an overlap with another period is refused (409). A cap is blank (none) or a
          // whole number of at least 1 (else 400).
          submit({ name: name.trim(), from: from.trim() || null, to: to.trim() || null, cap: cap.trim() || null, user });
        }}
      >
        <input
          data-testid="period-form-name"
          placeholder="Period name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            save.reset();
          }}
        />{' '}
        <input
          type="date"
          data-testid="period-form-from"
          aria-label="From"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            save.reset();
          }}
        />{' '}
        <input
          type="date"
          data-testid="period-form-to"
          aria-label="To"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            save.reset();
          }}
        />{' '}
        <input
          data-testid="period-form-cap"
          aria-label="Open claims cap per person"
          placeholder="Cap (optional)"
          inputMode="numeric"
          value={cap}
          onChange={(e) => {
            setCap(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <p role="alert" data-testid="period-form-error">
            A period needs a name not already used, a from-date on or before its to-date, and must not
            overlap another period; a cap, if given, must be a whole number of at least 1.
          </p>
        )}
      </form>
      <GeneratePeriods sheetId={sheetId} user={user} />
      {periods.isError && <p role="alert" data-testid="periods-error">The periods could not be read.</p>}
      <ExportPeriods sheetId={sheetId} />
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Fiscal year</th>
            <th>Cap</th>
            <th>Claims</th>
            <th>Closed</th>
            <th>Locked</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">{fig(dueTotal(p))}</td>
              <td data-testid="period-fy">{fiscalYearOf(p.from, fiscalStart)}</td>
              <td data-testid="period-cap">{fig(p.cap ?? '')}</td>
              <td data-testid="period-claims-count">{periodClaimsCount(p, claims)}</td>
              <PeriodClose sheetId={sheetId} user={user} period={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * The period generators, sharing one result: monthly periods from the from-date's month to the
 * to-date's month, each named yyyy-mm (months already named or overlapping a period are left out;
 * a blank date is the sheet's today; a to-date before the from-date is refused), and a fiscal
 * year's twelve monthly periods (from the first of the sheet's fiscal start month in the year
 * typed), made exactly the same way (a year that is not a whole number is refused), and a calendar
 * year's four quarters, named yyyy-Q1 to yyyy-Q4, each as the period form would add it (a quarter
 * already named or overlapping a period is left out; a year that is not a whole number is refused). Shows how many
 * the last press made (gone while the next press runs), or its error.
 */
type GenerateRequest =
  | { path: 'generate'; body: { from: string | null; to: string | null; user: string } }
  | { path: 'generate-fy'; body: { year: string; user: string } }
  | { path: 'generate-quarters'; body: { year: string; user: string } };

function GeneratePeriods({ sheetId, user }: { sheetId: string; user: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [year, setYear] = useState('');
  const [qYear, setQYear] = useState('');
  const queryClient = useQueryClient();
  const [gen, submit] = useSubmitOnce({
    mutationFn: (req: GenerateRequest) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/${req.path}`, req.body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  return (
    <div data-testid="period-generators">
      <form
        data-testid="period-generate-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ path: 'generate', body: { from: from.trim() || null, to: to.trim() || null, user } });
        }}
      >
        Generate monthly periods:{' '}
        <input
          type="date"
          data-testid="period-generate-from"
          aria-label="Generate from"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            gen.reset();
          }}
        />{' '}
        <input
          type="date"
          data-testid="period-generate-to"
          aria-label="Generate to"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            gen.reset();
          }}
        />{' '}
        <button type="submit" data-testid="period-generate" disabled={gen.isPending}>
          Generate
        </button>
      </form>
      <form
        data-testid="period-generate-fy-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ path: 'generate-fy', body: { year: year.trim(), user } });
        }}
      >
        Generate fiscal year: FY
        <input
          data-testid="period-generate-fy-year"
          aria-label="Fiscal year"
          placeholder="yyyy"
          inputMode="numeric"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            gen.reset();
          }}
        />{' '}
        <button type="submit" data-testid="period-generate-fy" disabled={gen.isPending}>
          Generate year
        </button>
      </form>
      <form
        data-testid="period-generate-quarters-form"
        onSubmit={(e) => {
          e.preventDefault();
          submit({ path: 'generate-quarters', body: { year: qYear.trim(), user } });
        }}
      >
        Generate quarters of year:{' '}
        <input
          data-testid="period-generate-quarters-year"
          aria-label="Calendar year"
          placeholder="yyyy"
          inputMode="numeric"
          value={qYear}
          onChange={(e) => {
            setQYear(e.target.value);
            gen.reset();
          }}
        />{' '}
        <button type="submit" data-testid="period-generate-quarters" disabled={gen.isPending}>
          Generate quarters
        </button>
      </form>
      {gen.isSuccess && (
        <p>
          Made: <strong data-testid="period-generated">{gen.data.made}</strong>
        </p>
      )}
      {gen.isError && (
        <p role="alert" data-testid="period-generate-error">
          {gen.variables?.path === 'generate-fy'
            ? 'The fiscal year could not be generated: the year must be a whole number, yyyy.'
            : gen.variables?.path === 'generate-quarters'
            ? 'The quarters could not be generated: the year must be a whole number, yyyy.'
            : 'The periods could not be generated: the to-date must be on or after the from-date.'}
        </p>
      )}
    </div>
  );
}

/**
 * A period's closed yes/soft/no and the buttons that close, soft-close and reopen it. Closing fixes its
 * due-total; soft-closing fixes it too while claims dated in it can still change (closing a
 * soft-closed period fixes it afresh);
 * reopening (stewards, unless the permissions say otherwise) makes it live again. Closing a closed
 * period, reopening an open one, or either by a role the permissions do not allow, is refused, which shows the period's error until the next
 * action on it. A steward locks and unlocks it; a locked period cannot be reopened. Anyone else,
 * locking a locked period or unlocking an unlocked one, is refused the same way.
 */
type PeriodAction = 'close' | 'soft-close' | 'reopen' | 'lock' | 'unlock';

const PAST: Record<PeriodAction, string> = {
  close: 'closed', 'soft-close': 'soft-closed', reopen: 'reopened', lock: 'locked', unlock: 'unlocked',
};

function PeriodClose({ sheetId, user, period }: { sheetId: string; user: string; period: Period }) {
  const queryClient = useQueryClient();
  const act = useMutation({
    mutationFn: (action: PeriodAction) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/${period.id}/${action}`, { user }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const run = (action: PeriodAction) => {
    act.reset();
    act.mutate(action);
  };
  return (
    <>
      <td data-testid="period-closed">{period.closed ? 'yes' : period.softClosed ? 'soft' : 'no'}</td>
      <td data-testid="period-locked">{period.locked ? 'yes' : 'no'}</td>
      <td>
        <button type="button" data-testid="period-close" disabled={act.isPending} onClick={() => run('close')}>
          Close
        </button>{' '}
        <button type="button" data-testid="period-soft-close" disabled={act.isPending} onClick={() => run('soft-close')}>
          Soft close
        </button>{' '}
        <button type="button" data-testid="period-reopen" disabled={act.isPending} onClick={() => run('reopen')}>
          Reopen
        </button>{' '}
        <button type="button" data-testid="period-lock" disabled={act.isPending} onClick={() => run('lock')}>
          Lock
        </button>{' '}
        <button type="button" data-testid="period-unlock" disabled={act.isPending} onClick={() => run('unlock')}>
          Unlock
        </button>
        {act.isError && (
          <span role="alert" data-testid="period-error">
            {' '}
            The period could not be {PAST[act.variables ?? 'close']}
            {act.error instanceof HttpError && act.error.status === 403 ? ': your role is not allowed to (see the permissions).' : '.'}
          </span>
        )}
      </td>
    </>
  );
}

export const contribution = SheetBody.fill({ order: 7, Component: Periods });
