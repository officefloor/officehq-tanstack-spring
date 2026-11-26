import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { counts, useClaims } from '../claims/useClaims';
import { claimDue, sumSkippingNa, useRates } from '../rates/useRates';
import { periodsKey, usePeriods, type PeriodView } from './usePeriods';

type Fields = { name: string; from: string; to: string };
const EMPTY: Fields = { name: '', from: '', to: '' };
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's periods, each with its due-total (the due of the counting claims dated in it), and a
// form that adds one. A period whose name is taken, whose to-date is before its from-date, or which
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
      if (f.name === '' || !DATE.test(f.to) || (f.from !== '' && !DATE.test(f.from)) || (f.from !== '' && f.to < f.from)) {
        return Promise.reject(new Error('invalid period'));
      }
      // A blank from-date takes the sheet's today.
      return postJson<PeriodView>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, {
        name: f.name,
        from: f.from || null,
        to: f.to,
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

  const dueTotal = (p: PeriodView) => {
    const dues: string[] = [];
    for (const person of people.data ?? []) {
      for (const c of claims.data ?? []) {
        if (c.personId !== person.id || !counts(c) || c.date < p.from || c.date > p.to) continue;
        dues.push(claimDue(c, rates.data, person.grade));
      }
    }
    return sumSkippingNa(dues);
  };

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
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">{dueTotal(p)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="period-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ name: fields.name.trim(), from: fields.from.trim(), to: fields.to.trim() });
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
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {save.isError && (
          <p role="alert" data-testid="period-form-error">
            A period needs a name not already used on the sheet, a to-date not before its from-date, and
            dates that do not overlap another period.
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7, Component: Periods });
