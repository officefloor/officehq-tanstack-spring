import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { counts, useClaims } from '../claims/claims';
import { gradesOf, heldIds, usePeople } from '../people/people';
import { claimDue, format, useRates } from '../rates/rates';
import { useFloor, useLate } from '../settings/settings';
import { periodsKey, usePeriods, type Period } from './periods';

const NAME = /^[A-Za-z0-9._-]{1,100}$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

type Fields = { name: string; from: string; to: string };
const EMPTY: Fields = { name: '', from: '', to: '' };

// The sheet's periods, each with its due-total — the due figures of the counted claims whose date
// falls in it, or once closed the total fixed then — whether it is closed, the button that closes
// it, the button that reopens it (a steward's only), and the form that adds one (a blank from-date takes the sheet's today).
function Periods({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const periods = usePeriods(sheet);
  const claims = useClaims(sheet);
  const people = usePeople(sheet);
  const rates = useRates(sheet);
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const [fields, setFields] = useState<Fields>(EMPTY);

  const dueTotal = (p: Period): string => {
    if (p.closed && p.closedTotal !== null) return p.closedTotal;
    const grades = new Map((people.data ?? []).map((x) => [x.id, gradesOf(x)]));
    const held = heldIds(people.data);
    const sum = (claims.data ?? [])
      .filter((c) => counts(c, held) && p.from <= c.date && c.date <= p.to)
      .reduce((s, c) => s + (claimDue(c, grades.get(c.personId), rates.data, floor, late) ?? 0n), 0n);
    return format(sum);
  };

  // Closing or reopening a period (reopening is a steward's only): a refusal is shown as that period's
  // error until the next close or reopen is pressed.
  const act = useMutation({
    mutationFn: ({ p, action }: { p: Period; action: 'close' | 'reopen' }) =>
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
      return postJson<Period>(`/api/sheets/${encodeURIComponent(sheet)}/periods`, {
        name: body.name,
        from: body.from === '' ? null : body.from,
        to: body.to,
      });
    },
    onSuccess: async () => {
      setFields(EMPTY);
      await qc.invalidateQueries({ queryKey: periodsKey(sheet) });
    },
  });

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
            <th></th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">{dueTotal(p)}</td>
              <td data-testid="period-closed">{p.closed ? 'yes' : 'no'}</td>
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
                  data-testid="period-reopen"
                  disabled={act.isPending}
                  onClick={() => {
                    act.reset();
                    act.mutate({ p, action: 'reopen' });
                  }}
                >
                  Reopen
                </button>
                {act.isError && act.variables?.p.id === p.id && (
                  <span data-testid="period-error" role="alert">
                    {' '}
                    {act.variables.action === 'close'
                      ? 'This period is already closed.'
                      : 'Only a steward can reopen a period, and only a closed one.'}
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
            return save.mutateAsync({ name: fields.name.trim(), from: fields.from.trim(), to: fields.to.trim() });
          });
        }}
      >
        <input data-testid="period-form-name" placeholder="Name" value={fields.name} onChange={set('name')} />{' '}
        <input data-testid="period-form-from" placeholder="From YYYY-MM-DD (blank: today)" value={fields.from} onChange={set('from')} />{' '}
        <input data-testid="period-form-to" placeholder="To YYYY-MM-DD" value={fields.to} onChange={set('to')} />{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <span data-testid="period-form-error" role="alert">
            Enter a name not already used, and dates as YYYY-MM-DD with the to-date on or after the from-date, not
            overlapping another period.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6, Component: Periods });
