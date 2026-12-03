import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { countsLive, heldIdsOf, isOpen, useClaims } from '../claims/useClaims';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { gradeOn, GRADES, usePeople, type Grade } from '../people/usePeople';
import { useSettings } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { keepsFigure, useClaimDue, money, trimmedSum, useRateOf, useRates, useSetRate } from './useRates';

/**
 * Each grade's rate in force on the sheet's today (n/a when none applies), every rate set with its
 * from-date and to-date, and the form that sets one.
 */
function Rates({ sheetId }: { sheetId: string }) {
  const rateOf = useRateOf(sheetId);
  const all = useRates(sheetId).data ?? [];
  const save = useSetRate(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [grade, setGrade] = useState<Grade>('A');
  const [rate, setRate] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    // a rate that is not a percent of 0.00 or more with up to two decimals, or a from-date that
    // is not a date, or a to-date that is not a date or is before the from-date, is refused (400);
    // a blank from-date sets the rate from the beginning of time, a blank to-date sets no end
    submitOnce(
      { grade, rate, from, to },
      {
        onSuccess: () => {
          setRate('');
          setFrom('');
          setTo('');
        },
      },
    );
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
        <label>
          From{' '}
          <input
            data-testid="rate-form-from"
            placeholder="yyyy-mm-dd (blank: always)"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            data-testid="rate-form-to"
            placeholder="yyyy-mm-dd (blank: no end)"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            Choose a grade, enter a rate of 0.00 or more with up to two decimals, a from-date as yyyy-mm-dd or blank, and a to-date as yyyy-mm-dd (not before the from-date) or blank.
          </p>
        )}
      </form>
      <table data-testid="rate-current">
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
              <td data-testid={`rate-current-${g}`}>{rateOf(g) ?? 'n/a'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>To</th>
            <th>Rate %</th>
          </tr>
        </thead>
        <tbody>
          {[...all]
            .sort((a, b) => a.grade.localeCompare(b.grade) || (a.from ?? '').localeCompare(b.from ?? ''))
            .map((r) => (
              <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
                <td data-testid="rate-grade">{r.grade}</td>
                <td data-testid="rate-from">{r.from ?? 'start'}</td>
                <td data-testid="rate-to">{r.to ?? ''}</td>
                <td data-testid="rate-pct">{r.rate}</td>
              </tr>
            ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * A person's due-total in hundredths: the sum of the already-rounded figures of their claims that
 * count (each as its claim row shows it; n/a ones add nothing), 0.00 with none. Null (n/a) when
 * their grade in force today has no rate today — unless a claim keeps a figure (settled, or bound by a
 * statement), or has a due at another grade (the one the person had on its date), or is dated on or
 * before today and has a due (at a rate since ended): then the figures there are. Not capped.
 */
function useUncappedDueTotals(sheetId: string): (personId: number) => bigint | null {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rateOf = useRateOf(sheetId);
  const dueOfClaim = useClaimDue(sheetId);
  const today = useSheetToday(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const grade = person?.grade ?? '';
    // a person's OPEN claims dated within one of their holds (and unbound) count in no live total
    const heldIds = heldIdsOf(person ? [person] : []);
    const mine = claims.filter((c) => c.personId === personId && countsLive(c, heldIds));
    const keptFigure = mine.some(
      (c) =>
        keepsFigure(c) ||
        (gradeOn(person, c.date) !== grade && dueOfClaim(c, gradeOn(person, c.date)) !== null) ||
        (c.date <= today && dueOfClaim(c, gradeOn(person, c.date)) !== null),
    );
    if (rateOf(grade) === null && !keptFigure) return null;
    return mine.reduce((sum, c) => sum + (dueOfClaim(c, gradeOn(person, c.date)) ?? 0n), 0n);
  };
}

/** The sheet's cap in hundredths: a person's due-total is at most it; null when none is set. */
function useCap(sheetId: string): bigint | null {
  const cap = useSettings(sheetId).data?.cap ?? null;
  // the server gives it with two decimals
  return cap === null ? null : BigInt(cap.replace('.', ''));
}

/**
 * A person's due-total in hundredths, as everything that adds due-totals up uses it: the sum of
 * their figures (see {@link useUncappedDueTotals}), at most the sheet's cap; n/a is not capped.
 */
export function useDueTotals(sheetId: string): (personId: number) => bigint | null {
  const uncapped = useUncappedDueTotals(sheetId);
  const cap = useCap(sheetId);
  return (personId) => {
    const due = uncapped(personId);
    return due !== null && cap !== null && due > cap ? cap : due;
  };
}

/** A person's excess in hundredths: how far the sum of their figures is above the cap; 0 otherwise (and for n/a). */
export function useExcess(sheetId: string): (personId: number) => bigint {
  const uncapped = useUncappedDueTotals(sheetId);
  const cap = useCap(sheetId);
  return (personId) => {
    const due = uncapped(personId);
    return due !== null && cap !== null && due > cap ? due - cap : 0n;
  };
}

function DueTotalHead() {
  return (
    <>
      <th>Due</th>
      <th>Excess</th>
    </>
  );
}

/** The person's due-total (their claims' rounded figures added up, at most the cap; n/a as above) and their excess over the cap. */
function PersonDueTotal({ sheetId, personId }: { sheetId: string; personId: number }) {
  const due = useDueTotals(sheetId)(personId);
  const excess = useExcess(sheetId)(personId);
  return (
    <>
      <td data-testid="person-due-total">{due === null ? 'n/a' : money(due)}</td>
      <td data-testid="person-excess">{money(excess)}</td>
    </>
  );
}

/**
 * The sheet's due-total: everyone's due-total added up, skipping those that are n/a, leaving out
 * the single highest and lowest when three or more people have a figure.
 */
export function useSheetDueTotal(sheetId: string): bigint {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);
  return trimmedSum(people.map((p) => dueOfPerson(p.id)).filter((d): d is bigint => d !== null));
}

function SheetDueTotal({ sheetId }: { sheetId: string }) {
  const total = useSheetDueTotal(sheetId);
  return (
    <p>
      Due total: <strong data-testid="rollup-due-total">{money(total)}</strong>
    </p>
  );
}

/** A person's settled-total and open-total in hundredths: the dues shown of their SETTLED, and of
 *  their OPEN and PENDING, claims that count live (n/a ones add nothing). Together they make the
 *  uncapped due-total. */
export function useSplitTotals(sheetId: string): (personId: number) => { settled: bigint; open: bigint } {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const heldIds = heldIdsOf(person ? [person] : []);
    let settled = 0n;
    let open = 0n;
    for (const c of claims) {
      if (c.personId !== personId || !countsLive(c, heldIds)) continue;
      const due = dueOfClaim(c, gradeOn(person, c.date)) ?? 0n;
      if (c.status === 'SETTLED') settled += due;
      else if (isOpen(c)) open += due;
    }
    return { settled, open };
  };
}

function SplitTotalHead() {
  return (
    <>
      <th>Settled</th>
      <th>Open</th>
    </>
  );
}

/** The person's settled-total and open-total. */
function PersonSplitTotals({ sheetId, personId }: { sheetId: string; personId: number }) {
  const { settled, open } = useSplitTotals(sheetId)(personId);
  return (
    <>
      <td data-testid="person-settled-total">{money(settled)}</td>
      <td data-testid="person-open-total">{money(open)}</td>
    </>
  );
}

/** The sheet's settled-total and open-total: everyone's added up (not trimmed). */
function SheetSplitTotals({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const splitOf = useSplitTotals(sheetId);
  const all = people.map((p) => splitOf(p.id));
  return (
    <p>
      Settled total: <strong data-testid="rollup-settled-total">{money(all.reduce((s, t) => s + t.settled, 0n))}</strong>,
      open total: <strong data-testid="rollup-open-total">{money(all.reduce((s, t) => s + t.open, 0n))}</strong>
    </p>
  );
}

export const contributions = [
  PersonHead.fill({ order: 15.5, Component: SplitTotalHead }),
  PersonRow.fill({ order: 15.5, Component: PersonSplitTotals }),
  SheetView.fill({ order: 21.5, Component: SheetSplitTotals }),
  SheetView.fill({ order: 5, Component: Rates }),
  PersonHead.fill({ order: 15, Component: DueTotalHead }),
  PersonRow.fill({ order: 15, Component: PersonDueTotal }),
  SheetView.fill({ order: 21, Component: SheetDueTotal }),
];
