import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { GRADES, usePeople, type Grade, type PersonView } from '../people/usePeople';
import { counts, useClaims, type ClaimView } from '../claims/useClaims';
import { useSheetToday } from '../sheet/useSheet';
import { claimDue, rateOn, ratesKey, sumSkippingNa, useLate, useRates, type Late, type RateView } from './useRates';
import { useSettings } from '../access/useAccess';

const PCT = /^\d{1,5}(\.\d{1,2})?$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The sheet's rates: per grade the rate in force on the sheet's today, every rate the sheet holds
// (by grade, then from-date), and a form that sets one.
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const queryClient = useQueryClient();

  const save = useSingleFlightMutation({
    mutationFn: ({ g, p, f }: { g: Grade; p: string; f: string }) => {
      if (!PCT.test(p) || (f !== '' && !DATE.test(f))) return Promise.reject(new Error('invalid rate'));
      // A blank from-date means the rate applies from the beginning of time.
      return putJson<RateView>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${g}`, {
        pct: p,
        from: f || null,
        user,
      });
    },
    onSuccess: async () => {
      setPct('');
      setFrom('');
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  return (
    <section data-testid="rates-panel">
      <h2>Rates</h2>
      <table data-testid="rate-current-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate % today</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{(today ? rateOn(rates.data, g, today) : undefined) ?? 'n/a'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {(rates.data ?? []).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td data-testid="rate-grade">{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? ''}</td>
              <td data-testid="rate-pct">{r.pct}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          save.mutate({ g: grade, p: pct.trim(), f: from.trim() });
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
        <label>
          From{' '}
          <input
            type="date"
            data-testid="rate-form-from"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            A rate is a percent of 0.00 or more, with at most two decimals, and an optional from-date.
          </p>
        )}
      </form>
    </section>
  );
}

function DueHead() {
  return <th>Due total</th>;
}

/**
 * A person's due-total: the sum of the figures of their claims that count (each already rounded:
 * a settled claim's frozen due, a stated claim's bound figure, or else its live due). 'n/a' when their
 * grade has no rate in force on the sheet's today, unless a counting claim keeps a fixed figure.
 */
function personDueTotal(person: PersonView, mine: ClaimView[], rates: RateView[] | undefined, today: string, floor: string | undefined, late: Late | undefined): string {
  const held = person.held ? new Set([person.id]) : undefined;
  const counted = mine.filter((c) => counts(c, held));
  const rateToday = today ? rateOn(rates, person.grade, today) : undefined;
  if (rateToday === undefined && !counted.some((c) => c.settledDue !== null || (c.stated && c.statedDue !== null))) return 'n/a';
  return sumSkippingNa(counted.map((c) => claimDue(c, rates, person.grade, floor, late)));
}

function PersonDueTotal({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return <td data-testid="person-due-total">{personDueTotal(person, mine, rates.data, today, floor, late)}</td>;
}

// The sheet's due-total: everyone's due-total added up, skipping those with no rate.
function DueTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const totals = (people.data ?? []).map((p) =>
    personDueTotal(p, (claims.data ?? []).filter((c) => c.personId === p.id), rates.data, today, floor, late),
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
