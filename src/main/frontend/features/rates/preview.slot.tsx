import { useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { useClaims, type Claim } from '../claims/claims';
import { useGrades, gradesOf, usePeople, type Grade, type Person } from '../people/people';
import { useFloor, useLate } from '../settings/settings';
import { PERCENT, claimDue, fixed, format, type Late, type OnDate, type Rate, useRates } from './rates';
import { useFigures } from '../locale/locale';

export type RatePreview = { count: number; diff: bigint };

/** What a candidate rate for a grade would change, were it the grade's only rate on every date: how many OPEN and
 *  PENDING claims of people on that grade (the grade in force on the claim's date) would show a different due, and
 *  the sum of new due minus current due, in hundredths. A claim bound by a statement (or settled) keeps its figure;
 *  a claim with no due counts as 0.00. Nothing is saved. */
export function ratePreview(grade: Grade, pct: string, people: Person[], claims: Claim[], rates: Rate[] | undefined,
                            floor: OnDate, late: Late): RatePreview {
  const candidate: Rate[] = [
    ...(rates ?? []).filter((r) => r.grade !== grade),
    { grade, rate: pct, from: null, to: null },
  ];
  const byId = new Map(people.map((p) => [p.id, p]));
  let count = 0;
  let diff = 0n;
  for (const c of claims) {
    if (c.status !== 'OPEN' && c.status !== 'PENDING') continue;
    if (fixed(c)) continue;
    const grades = gradesOf(byId.get(c.personId));
    if (grades === undefined || grades(c.date) !== grade) continue;
    const now = claimDue(c, grades, rates, floor, late);
    const next = claimDue(c, grades, candidate, floor, late);
    if (now === next) continue;
    count += 1;
    diff += (next ?? 0n) - (now ?? 0n);
  }
  return { count, diff };
}

// The rates panel's preview: a grade, a candidate rate and a button that shows how many open claims would change
// due, and by how much in all, were that rate the grade's on every date.
function RatePreviewForm({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const fig = useFigures();
  const people = usePeople(sheet).data ?? [];
  const claims = useClaims(sheet).data ?? [];
  const rates = useRates(sheet).data;
  const floor = useFloor(sheet);
  const late = useLate(sheet);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<RatePreview | undefined>();
  const [error, setError] = useState(false);

  const clear = () => {
    setResult(undefined);
    setError(false);
  };

  return (
    <form
      data-testid="rate-preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        clear();
        const rate = pct.trim();
        // shown on the next turn, so the old result is gone while the preview is worked out
        setTimeout(() => {
          if (!PERCENT.test(rate)) setError(true);
          else setResult(ratePreview(grade, rate, people, claims, rates, floor, late));
        }, 0);
      }}
    >
      <h3>Preview a rate</h3>
      <label>
        Grade{' '}
        <select
          data-testid="rate-preview-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            clear();
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        Rate %{' '}
        <input
          data-testid="rate-preview-pct"
          placeholder="0.00"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            clear();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-preview">
        Preview
      </button>
      {result && (
        <span>
          {' '}Claims changed: <strong data-testid="rate-preview-count">{result.count}</strong>, difference:{' '}
          <strong data-testid="rate-preview-diff">{fig(format(result.diff))}</strong>
        </span>
      )}
      {error && (
        <span data-testid="rate-preview-error" role="alert">
          Enter a rate of 0.00 or more with up to two decimals.
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 5.1, Component: RatePreviewForm });
