import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { claimDue } from '../claims/figure';
import { counts, heldIds, useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useSheetToday } from '../sheet/useSheet';
import { periodsKey, usePeriods } from './usePeriods';
import type { Period } from './usePeriods';

/**
 * The sheet's periods, each with its due-total (the figures of the claims that count whose date
 * falls in it, as their people's due-totals add them), and the form that adds one.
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

  const held = heldIds(people);
  const dueTotal = (p: Period): string => {
    if (p.closed && p.closedTotal !== null) return p.closedTotal;
    const total = claims
      .filter((c) => counts(c, held.has(c.personId)) && p.from <= c.date && c.date <= p.to)
      .reduce((sum, c) => {
        const person = people.find((x) => x.id === c.personId);
        const figure = person ? claimDue(c, person, rates, floor, late) : undefined;
        return figure === undefined ? sum : sum + figure;
      }, 0n);
    return showHundredths(total);
  };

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
 * A period's closed yes/no and the buttons that close and reopen it. Closing fixes its due-total;
 * reopening (stewards only) makes it live again. Closing a closed period, reopening an open one, or
 * reopening by anyone but a steward is refused, which shows the period's error until the next
 * action on it.
 */
function PeriodClose({ sheetId, user, period }: { sheetId: string; user: string; period: Period }) {
  const queryClient = useQueryClient();
  const act = useMutation({
    mutationFn: (action: 'close' | 'reopen') =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/${period.id}/${action}`, { user }),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) }),
  });
  const run = (action: 'close' | 'reopen') => {
    act.reset();
    act.mutate(action);
  };
  return (
    <>
      <td data-testid="period-closed">{period.closed ? 'yes' : 'no'}</td>
      <td>
        <button type="button" data-testid="period-close" disabled={act.isPending} onClick={() => run('close')}>
          Close
        </button>{' '}
        <button type="button" data-testid="period-reopen" disabled={act.isPending} onClick={() => run('reopen')}>
          Reopen
        </button>
        {act.isError && (
          <span role="alert" data-testid="period-error">
            {' '}
            The period could not be {act.variables === 'reopen' ? 'reopened' : 'closed'}.
          </span>
        )}
      </td>
    </>
  );
}

export const contribution = SheetBody.fill({ order: 7, Component: Periods });
