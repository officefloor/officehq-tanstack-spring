import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { periodDueTotal, periodsKey, usePeriods } from './usePeriods';
import type { Period } from './usePeriods';

/**
 * The sheet's periods, each with its due-total (the figures, as shown now, of the claims dated in it
 * that counted by the status each had at the end of its last day), and the form that adds one.
 */
function Periods({ sheetId, user }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId);
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, useSheetToday(sheetId));
  const [name, setName] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; from: string | null; to: string | null; user: string }) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setName('');
      setFrom('');
      setTo('');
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
          // to-date, or an overlap with another period is refused (409).
          submit({ name: name.trim(), from: from.trim() || null, to: to.trim() || null, user });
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
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <p role="alert" data-testid="period-form-error">
            A period needs a name not already used, a from-date on or before its to-date, and must not
            overlap another period.
          </p>
        )}
      </form>
      <GeneratePeriods sheetId={sheetId} user={user} />
      {periods.isError && <p role="alert" data-testid="periods-error">The periods could not be read.</p>}
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Period</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th />
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">{dueTotal(p)}</td>
              <PeriodClose sheetId={sheetId} user={user} period={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * Generates one period per calendar month, from the from-date's month to the to-date's month, each
 * named yyyy-mm; months already named or overlapping a period are left out. Shows how many were
 * made (gone while the next press runs); a to-date before the from-date is refused with an error.
 * A blank date is the sheet's today.
 */
function GeneratePeriods({ sheetId, user }: { sheetId: string; user: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();
  const [gen, submit] = useSubmitOnce({
    mutationFn: (body: { from: string | null; to: string | null; user: string }) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  return (
    <form
      data-testid="period-generate-form"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ from: from.trim() || null, to: to.trim() || null, user });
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
      {gen.isSuccess && (
        <>
          {' '}Made: <strong data-testid="period-generated">{gen.data.made}</strong>
        </>
      )}
      {gen.isError && (
        <span role="alert" data-testid="period-generate-error">
          {' '}The periods could not be generated: the to-date must be on or after the from-date.
        </span>
      )}
    </form>
  );
}

/**
 * A period's closed yes/soft/no and the buttons that close, soft-close and reopen it. Closing fixes its
 * due-total; soft-closing fixes it too while claims dated in it can still change (closing a
 * soft-closed period fixes it afresh);
 * reopening (stewards, unless the permissions say otherwise) makes it live again. Closing a closed
 * period, reopening an open one, or either by a role the permissions do not allow, is refused, which shows the period's error until the next
 * action on it.
 */
type PeriodAction = 'close' | 'soft-close' | 'reopen';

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
      <td>
        <button type="button" data-testid="period-close" disabled={act.isPending} onClick={() => run('close')}>
          Close
        </button>{' '}
        <button type="button" data-testid="period-soft-close" disabled={act.isPending} onClick={() => run('soft-close')}>
          Soft close
        </button>{' '}
        <button type="button" data-testid="period-reopen" disabled={act.isPending} onClick={() => run('reopen')}>
          Reopen
        </button>
        {act.isError && (
          <span role="alert" data-testid="period-error">
            {' '}
            The period could not be {act.variables === 'reopen' ? 'reopened' : act.variables === 'soft-close' ? 'soft-closed' : 'closed'}
            {act.error instanceof HttpError && act.error.status === 403 ? ': your role is not allowed to (see the permissions).' : '.'}
          </span>
        )}
      </td>
    </>
  );
}

export const contribution = SheetBody.fill({ order: 7, Component: Periods });
