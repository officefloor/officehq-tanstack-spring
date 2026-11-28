import { useState } from 'react';
import type { FormEvent } from 'react';
import { useGrades, gradeOn, usePeople } from '../people/people';
import { isOpen, useClaims } from '../claims/claims';
import { lateOf, useSheetInfo } from '../sheet/sheet';
import { NA, claimDue, isBound, useRates } from './rates';
import type { Rate } from './rates';
import { useFig } from '../locale/locale';

type Result = { count: number; diff: string };

/** A two-decimal string as exact hundredths (n/a as none). */
function cents(v: string): bigint {
  if (v === NA) return 0n;
  const t = v.trim();
  const negative = t.startsWith('-');
  const [whole, frac = ''] = (negative ? t.slice(1) : t).split('.');
  const h = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -h : h;
}

function show(h: bigint): string {
  const negative = h < 0n;
  const s = (negative ? -h : h).toString().padStart(3, '0');
  return `${negative ? '-' : ''}${s.slice(0, -2)}.${s.slice(-2)}`;
}

const PCT = /^\s*\d{1,7}(\.\d{1,2})?\s*$/;

/**
 * The rates panel's preview: for a grade and a candidate rate, how many OPEN and PENDING claims of
 * people on that grade (the grade in force on the claim's date) would show a different due were that
 * rate the grade's on every date, and the differences (new less current) added up. A claim bound by
 * a statement keeps its figure; a settled one is not counted. Nothing is saved.
 */
export function RatePreview() {
  const grades = useGrades();
  const fig = useFig();
  const claims = useClaims();
  const people = usePeople();
  const rates = useRates();
  const info = useSheetInfo();
  const [grade, setGrade] = useState<string>('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState(false);
  const [running, setRunning] = useState(false);

  const clear = () => {
    setResult(null);
    setError(false);
  };

  const preview = async (e: FormEvent) => {
    e.preventDefault();
    clear();
    if (!PCT.test(pct)) {
      setError(true);
      return;
    }
    setRunning(true);
    try {
      const [c, p, r, i] = await Promise.all([claims.refetch(), people.refetch(), rates.refetch(), info.refetch()]);
      if (!c.data || !p.data || !r.data || !i.data) throw new Error('not loaded');
      const late = lateOf(i.data);
      const floor = i.data.floor;
      const candidate: Rate = { grade, pct: Number(pct.trim()).toFixed(2), from: null, to: null };
      const tried = [...r.data.filter((x) => x.grade !== grade), candidate];
      const byId = new Map(p.data.map((x) => [x.id, x]));
      let count = 0;
      let total = 0n;
      for (const claim of c.data) {
        if (!isOpen(claim.status) || isBound(claim)) continue;
        const person = byId.get(claim.personId);
        if (!person) continue;
        const g = gradeOn(person, claim.date);
        if (g !== grade) continue;
        const now = claimDue(claim, g, r.data, floor, late);
        const next = claimDue(claim, g, tried, floor, late);
        if (now === next) continue;
        count++;
        total += cents(next) - cents(now);
      }
      setResult({ count, diff: show(total) });
    } catch {
      setError(true);
    } finally {
      setRunning(false);
    }
  };

  return (
    <form onSubmit={preview} data-testid="rate-preview-form">
      <select
        data-testid="rate-preview-grade"
        value={grade}
        onChange={(e) => {
          setGrade(e.target.value);
          clear();
        }}
      >
        {grades.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>
      <input
        data-testid="rate-preview-pct"
        placeholder="Candidate percent"
        inputMode="decimal"
        value={pct}
        onChange={(e) => {
          setPct(e.target.value);
          clear();
        }}
      />
      <button type="submit" data-testid="rate-preview" disabled={running}>
        Preview
      </button>
      {result && (
        <span>
          {' '}Claims changed <strong data-testid="rate-preview-count">{result.count}</strong>, difference{' '}
          <strong data-testid="rate-preview-diff">{fig(result.diff)}</strong>
        </span>
      )}
      {error && <span data-testid="rate-preview-error">Enter a percent of 0.00 or more (up to two decimals).</span>}
    </form>
  );
}
