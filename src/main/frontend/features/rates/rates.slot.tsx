import { useState, type FormEvent } from 'react';
import { claimed, useClaims } from '../claims/useClaims';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { GRADES, usePeople, type Grade } from '../people/usePeople';
import { dueOf, money, useRateOf, useSetRate } from './useRates';

/** The sheet's rate for each grade (n/a when none is set), and the form that sets one. */
function Rates({ sheetId }: { sheetId: string }) {
  const rateOf = useRateOf(sheetId);
  const save = useSetRate(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [rate, setRate] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    save.reset();
    // a rate that is not a percent of 0.00 or more with up to two decimals is refused (400)
    save.mutate({ grade, rate }, { onSuccess: () => setRate('') });
  };

  return (
    <section data-testid="rates">
      <h2>Rates</h2>
      <form data-testid="rate-form" onSubmit={submit}>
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
            placeholder="0.00"
            value={rate}
            onChange={(e) => {
              setRate(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            Choose a grade and enter a rate of 0.00 or more with up to two decimals.
          </p>
        )}
      </form>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g} data-testid={`rate-row-${g}-start`}>
              <td data-testid="rate-grade">{g}</td>
              <td data-testid="rate-pct">
                <span data-testid={`rate-current-${g}`}>{rateOf(g) ?? 'n/a'}</span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/** A person's due-total in hundredths: their claimed at their grade's rate; null with no rate. */
function useDueTotals(sheetId: string): (personId: number) => bigint | null {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rateOf = useRateOf(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const rate = person ? rateOf(person.grade) : null;
    if (rate === null) return null;
    return dueOf(claimed(claims.filter((c) => c.personId === personId)), rate);
  };
}

function DueTotalHead() {
  return <th>Due</th>;
}

/** The person's due-total: their claimed times their grade's rate / 100; n/a with no rate. */
function PersonDueTotal({ sheetId, personId }: { sheetId: string; personId: number }) {
  const due = useDueTotals(sheetId)(personId);
  return <td data-testid="person-due-total">{due === null ? 'n/a' : money(due)}</td>;
}

/** The sheet's due-total: everyone's due-total added up, skipping those that are n/a. */
function SheetDueTotal({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  const total = people.reduce((sum, p) => sum + (dueOfPerson(p.id) ?? 0n), 0n);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{money(total)}</strong>
    </p>
  );
}

export const contributions = [
  SheetView.fill({ order: 5, Component: Rates }),
  PersonHead.fill({ order: 15, Component: DueTotalHead }),
  PersonRow.fill({ order: 15, Component: PersonDueTotal }),
  SheetView.fill({ order: 21, Component: SheetDueTotal }),
];
