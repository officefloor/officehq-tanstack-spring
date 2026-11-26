import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { GRADES, usePeople, type Grade, type PersonView } from '../people/usePeople';
import { claimed, useClaims } from '../claims/useClaims';
import { due, rateFor, ratesKey, sumSkippingNa, useRates, type RateView } from './useRates';

const PCT = /^\d{1,5}(\.\d{1,2})?$/;

// The sheet's rate for each grade: the current rates, and a form that sets one.
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const rates = useRates(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: ({ g, p }: { g: Grade; p: string }) => {
      if (!PCT.test(p)) return Promise.reject(new Error('invalid rate'));
      return putJson<RateView>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${g}`, { pct: p, user });
    },
    onSuccess: async () => {
      setPct('');
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  return (
    <section data-testid="rates-panel">
      <h2>Rates</h2>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const current = rateFor(rates.data, g);
            return (
              <tr key={g} data-testid={current === undefined ? undefined : `rate-row-${g}-start`}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {current === undefined ? 'n/a' : <span data-testid="rate-pct">{current}</span>}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ g: grade, p: pct.trim() });
        }}
      >
        <label>
          Grade{' '}
          <select
            data-testid="rate-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
              save.reset();
            }}
          >
            {GRADES.map((g) => (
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
            inputMode="decimal"
            value={pct}
            onChange={(e) => {
              setPct(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            A rate is a percent of 0.00 or more, with at most two decimals.
          </p>
        )}
      </form>
    </section>
  );
}

function DueHead() {
  return <th>Due total</th>;
}

/** A person's due-total: their claimed times their grade's rate, divided by 100, rounded. */
function personDueTotal(person: PersonView, claimedTotal: string, rates: RateView[] | undefined): string {
  return due(claimedTotal, rateFor(rates, person.grade));
}

function PersonDueTotal({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return <td data-testid="person-due-total">{personDueTotal(person, claimed(mine), rates.data)}</td>;
}

// The sheet's due-total: everyone's due-total added up, skipping those with no rate.
function DueTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const totals = (people.data ?? []).map((p) =>
    personDueTotal(p, claimed((claims.data ?? []).filter((c) => c.personId === p.id)), rates.data),
  );
  return (
    <section data-testid="due-rollup">
      <p>
        Due total: <strong data-testid="rollup-due-total">{sumSkippingNa(totals)}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  SheetBody.fill({ order: 5, Component: Rates }),
  PersonHead.fill({ order: 20, Component: DueHead }),
  PersonCells.fill({ order: 20, Component: PersonDueTotal }),
  SheetBody.fill({ order: 25, Component: DueTotal }),
];
