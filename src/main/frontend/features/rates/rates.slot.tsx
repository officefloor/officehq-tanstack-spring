import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { counts, sumAmounts, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { GRADES, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { NA, PCT, due, hundredths, ratesKey, showDue, showHundredths, useRateByGrade } from './rates';
import type { Rate } from './rates';

type Fields = { grade: string; pct: string };
const EMPTY: Fields = { grade: 'A', pct: '' };

/** The sheet's rate for each grade, and the form that sets one. */
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const byGrade = useRateByGrade(sheetId);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      postJson<Rate>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`, { user, grade: f.grade, rate: f.pct.trim() }),
    onSuccess: async () => {
      setFields((prev) => ({ ...prev, pct: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
    onError: () => setError('That rate could not be set.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!PCT.test(fields.pct.trim())) {
      setError('Enter a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    save.mutate(fields);
  };

  return (
    <section data-testid="rates-panel">
      <h2>Rates</h2>
      <form data-testid="rate-form" onSubmit={submit}>
        <label>
          Grade{' '}
          <select data-testid="rate-form-grade" value={fields.grade} onChange={(e) => change({ grade: e.target.value })}>
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          Percent{' '}
          <input
            inputMode="decimal"
            data-testid="rate-form-pct"
            value={fields.pct}
            onChange={(e) => change({ pct: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {error && (
          <p role="alert" data-testid="rate-form-error">
            {error}
          </p>
        )}
      </form>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>Rate (%)</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => {
            const rate = byGrade.get(g);
            return (
              <tr key={g} data-testid={rate === undefined ? undefined : `rate-row-${g}-start`}>
                <td>{g}</td>
                <td data-testid={`rate-current-${g}`}>
                  {rate === undefined ? NA : <span data-testid="rate-pct">{rate}</span>}
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </section>
  );
}

/** A claim's due: the figure fixed when it was settled, else its amount times its person's grade rate. */
function claimDue(claim: Claim, person: Person, byGrade: Map<string, string>): bigint | null {
  return claim.settledDue !== null ? hundredths(claim.settledDue) : due(claim.amount, byGrade.get(person.grade));
}

/** A person's due-total: their claimed (OPEN and SETTLED claims) times their grade's rate, / 100,
 *  rounded half up. It stays live: only each settled claim's own due is fixed. */
function personDue(person: Person, claims: Claim[], byGrade: Map<string, string>): bigint | null {
  const claimed = sumAmounts(claims.filter((c) => c.personId === person.id && counts(c)).map((c) => c.amount));
  return due(claimed, byGrade.get(person.grade));
}

function DueHead() {
  return <th>Due total</th>;
}

function PersonDueTotal({ sheetId, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId);
  const byGrade = useRateByGrade(sheetId);
  return <td data-testid="person-due-total">{showDue(personDue(person, claims.data ?? [], byGrade))}</td>;
}

function ClaimDue({ sheetId, person, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const byGrade = useRateByGrade(sheetId);
  return (
    <span>
      due <span data-testid="claim-due">{showDue(claimDue(claim, person, byGrade))}</span>
    </span>
  );
}

/** The sheet's due-total: everyone's due-total added up, skipping n/a. */
function DueTotal({ sheetId }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const byGrade = useRateByGrade(sheetId);
  const total = (people.data ?? []).reduce((acc, p) => acc + (personDue(p, claims.data ?? [], byGrade) ?? 0n), 0n);
  return (
    <section data-testid="due-rollup">
      <p>
        Due total: <strong data-testid="rollup-due-total">{showHundredths(total)}</strong>
      </p>
    </section>
  );
}

export const contributions = [
  SheetMain.fill({ order: 5, Component: Rates }),
  PeopleHead.fill({ order: 30, Component: DueHead }),
  PersonRow.fill({ order: 30, Component: PersonDueTotal }),
  ClaimRow.fill({ order: 10, Component: ClaimDue }),
  SheetMain.fill({ order: 25, Component: DueTotal }),
];
