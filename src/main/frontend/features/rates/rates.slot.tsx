import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { counts, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { GRADES, usePeople } from '../people/people';
import type { Person } from '../people/people';
import { useSheetToday } from '../sheet/sheetToday';
import { NA, PCT, due, hundredths, rateOn, ratesKey, showDue, showHundredths, useRateOn, useRates } from './rates';
import type { Rate, RateOn } from './rates';
import { useSubmitOnce } from '../../query/useSubmitOnce';

type Fields = { grade: string; pct: string; from: string };
const EMPTY: Fields = { grade: 'A', pct: '', from: '' };

/** The sheet's rates, the rate in force on the sheet's today for each grade, and the form that sets one. */
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const rates = useRates(sheetId).data ?? [];
  const today = useSheetToday(sheetId, user);
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      postJson<Rate>(`/api/sheets/${encodeURIComponent(sheetId)}/rates`, {
        user,
        grade: f.grade,
        from: f.from.trim() === '' ? null : f.from.trim(),
        rate: f.pct.trim(),
      }),
    onSuccess: async () => {
      setFields((prev) => ({ ...prev, pct: '', from: '' }));
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
    onError: () => setError('That rate could not be set.'),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!PCT.test(fields.pct.trim())) {
      setError('Enter a percent of 0.00 or more, with up to two decimals.');
      return;
    }
    once(() => save.mutateAsync(fields));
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
        <label>
          From{' '}
          <input
            type="date"
            data-testid="rate-form-from"
            value={fields.from}
            onChange={(e) => change({ from: e.target.value })}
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
      <table data-testid="rate-current">
        <thead>
          <tr>
            <th>Grade</th>
            <th>In force today (%)</th>
          </tr>
        </thead>
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{(today && rateOn(rates, g, today)) || NA}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>Rate (%)</th>
          </tr>
        </thead>
        <tbody>
          {rates.map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td>{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? 'start'}</td>
              <td data-testid="rate-pct">{r.rate}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/** A due figure as a whole number of hundredths, or null for none. */
const figureOf = (v: string | null): bigint | null => (v === null ? null : hundredths(v));

/** A claim's due: the figure fixed when it was settled, else the figure its person's last statement
 *  bound it to, else its amount times its person's grade rate in force on the claim's date (n/a when
 *  none applies). */
function claimDue(claim: Claim, person: Person, rate: RateOn): bigint | null {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return figureOf(claim.statedDue);
  return due(claim.amount, rate(person.grade, claim.date));
}

/** A person's due-total: the sum of the already-rounded figures of their claims that count (OPEN and
 *  SETTLED). A settled claim keeps its frozen figure; a claim bound by the person's last statement
 *  keeps the figure it was bound to; any other is live — its amount times the grade's
 *  rate in force on the claim's date, rounded half to even. Nothing that counts sums to 0.00. A live
 *  claim with no rate on its date has no figure: the total is n/a when no claim has a figure and the
 *  grade has no rate on the sheet's today, otherwise the sum of the figures there are. */
function personDue(person: Person, claims: Claim[], rate: RateOn, today: string): bigint | null {
  const pct = today ? rate(person.grade, today) : undefined;
  let total = 0n;
  let anyFigure = false;
  for (const c of claims) {
    if (c.personId !== person.id || !counts(c)) continue;
    const figure =
      c.settledDue !== null
        ? hundredths(c.settledDue)
        : c.stated
          ? figureOf(c.statedDue)
          : c.status === 'SETTLED'
            ? null
            : due(c.amount, rate(person.grade, c.date));
    if (figure === null) continue;
    total += figure;
    anyFigure = true;
  }
  return pct === undefined && !anyFigure ? null : total;
}

function DueHead() {
  return <th>Due total</th>;
}

function PersonDueTotal({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  return <td data-testid="person-due-total">{showDue(personDue(person, claims.data ?? [], rate, today))}</td>;
}

function ClaimDue({ sheetId, person, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const rate = useRateOn(sheetId);
  return (
    <span>
      due <span data-testid="claim-due">{showDue(claimDue(claim, person, rate))}</span>
    </span>
  );
}

/** The sheet's due-total: everyone's due-total added up, skipping n/a. */
function DueTotal({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const today = useSheetToday(sheetId, user);
  const total = (people.data ?? []).reduce((acc, p) => acc + (personDue(p, claims.data ?? [], rate, today) ?? 0n), 0n);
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
