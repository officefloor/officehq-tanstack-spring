import { usePools } from '../pools/usePools';
import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson, putJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from '../people/columns';
import { usePeople, type Grade, type PersonView } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { useSheetToday } from '../sheet/useSheet';
import { claimDue, format, hundredths, lateOf, personDueTotal, personExcess, ownRates, rateOn, ratesKey, sumTrimmed, useLate, useRates, type RateView } from './useRates';
import { useSettings } from '../access/useAccess';
import { useSheet } from '../sheet/useSheet';
import { gradeOn } from '../people/usePeople';
import { isOpen } from '../claims/useClaims';
import { useGradeCodes } from '../grades/useGrades';

const PCT = /^\d{1,5}(\.\d{1,2})?$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const MONTHS = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'];

// The sheet's rates: per grade the rate in force on the sheet's today and on the first of each
// month of today's calendar year, every rate the sheet holds
// (by grade, then from-date) with its newest version and how many versions it has, and a form that
// sets one (setting a grade and from-date again adds a version).
function Rates({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const queryClient = useQueryClient();

  const save = useSingleFlightMutation({
    mutationFn: ({ g, p, f, t }: { g: Grade; p: string; f: string; t: string }) => {
      if (!PCT.test(p) || (f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t)) || (f !== '' && t !== '' && t < f)) {
        return Promise.reject(new Error('invalid rate'));
      }
      // A blank from-date means the rate applies from the beginning of time.
      return putJson<RateView>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${g}`, {
        pct: p,
        from: f || null,
        to: t || null,
        user,
      });
    },
    onSuccess: async () => {
      setPct('');
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });

  // Withdraw a rate's newest version (a steward only): the version before it applies again, or with
  // none the rate is gone. A refusal shows the rate form's error.
  const withdraw = useSingleFlightMutation({
    mutationFn: ({ g, f }: { g: Grade; f: string | null }) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/${g}/withdraw`, { from: f, user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
    },
  });
  const resetErrors = () => {
    save.reset();
    withdraw.reset();
  };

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
          {gradeCodes.map((g) => (
            <tr key={g}>
              <td>{g}</td>
              <td data-testid={`rate-current-${g}`}>{(today ? rateOn(rates.data, g, today) : undefined) ?? 'n/a'}</td>
            </tr>
          ))}
        </tbody>
      </table>
      {today && (
        <table data-testid="rate-calendar">
          <thead>
            <tr>
              <th>Grade</th>
              {MONTHS.map((m) => (
                <th key={m}>{`${today.slice(0, 4)}-${m}`}</th>
              ))}
            </tr>
          </thead>
          <tbody>
            {gradeCodes.map((g) => (
              <tr key={g}>
                <td>{g}</td>
                {MONTHS.map((m) => {
                  const month = `${today.slice(0, 4)}-${m}`;
                  return (
                    <td key={m} data-testid={`rate-month-${g}-${month}`}>
                      {rateOn(rates.data, g, `${month}-01`) ?? 'n/a'}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      )}
      <table data-testid="rate-list">
        <thead>
          <tr>
            <th>Grade</th>
            <th>From</th>
            <th>To</th>
            <th>Rate %</th>
            <th>Versions</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          {ownRates(rates.data).map((r) => (
            <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
              <td data-testid="rate-grade">{r.grade}</td>
              <td data-testid="rate-from">{r.from ?? ''}</td>
              <td data-testid="rate-to">{r.to ?? ''}</td>
              <td data-testid="rate-pct">{r.pct}</td>
              <td data-testid="rate-version">{r.version ?? 1}</td>
              <td>
                <button
                  type="button"
                  data-testid="rate-withdraw"
                  disabled={withdraw.isPending}
                  onClick={() => {
                    resetErrors();
                    withdraw.mutate({ g: r.grade, f: r.from });
                  }}
                >
                  Withdraw
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <form
        data-testid="rate-form"
        onSubmit={(e) => {
          e.preventDefault();
          resetErrors();
          save.mutate({ g: grade, p: pct.trim(), f: from.trim(), t: to.trim() });
        }}
      >
        <label>
          Grade{' '}
          <select
            data-testid="rate-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
              resetErrors();
            }}
          >
            {gradeCodes.map((g) => (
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
              resetErrors();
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
              resetErrors();
            }}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            type="date"
            data-testid="rate-form-to"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              resetErrors();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {withdraw.isError && (
          <p role="alert" data-testid="rate-form-error">
            Only a steward can withdraw a rate.
          </p>
        )}
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            A rate is a percent of 0.00 or more, with at most two decimals, an optional from-date and an optional to-date on or after it.
          </p>
        )}
      </form>
      <RatePreview sheetId={sheetId} user={user} />
    </section>
  );
}

type PreviewResult = { count: number; diff: string };

/**
 * What a candidate rate for a grade would change, computed from freshly read sheet data: the OPEN and
 * PENDING claims of people on the grade (the grade in force on the claim's date) whose due would differ
 * if the rate applied to the grade on every date, and the sum of new due minus current due. A claim a
 * statement binds keeps its figure; a settled claim is not counted. Nothing is saved.
 */
function RatePreview({ sheetId }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const rates = useRates(sheetId);
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const settings = useSettings(sheetId);
  const sheet = useSheet(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<PreviewResult | null>(null);
  const [error, setError] = useState(false);
  const [busy, setBusy] = useState(false);

  const clear = () => {
    setResult(null);
    setError(false);
  };

  const preview = async () => {
    clear();
    const p = pct.trim();
    if (!PCT.test(p)) {
      setError(true);
      return;
    }
    setBusy(true);
    try {
      const [r, ps, cs, st, sh] = await Promise.all([
        rates.refetch(),
        people.refetch(),
        claims.refetch(),
        settings.refetch(),
        sheet.refetch(),
      ]);
      const today = sh.data?.today ?? '';
      if (r.isError || ps.isError || cs.isError || st.isError || sh.isError || today === '') throw new Error('load failed');
      const current = r.data ?? [];
      const candidate: RateView[] = [
        ...current.filter((x) => x.grade !== grade),
        { grade, from: null, to: null, pct: format(hundredths(p)) },
      ];
      const late = lateOf(st.data, today);
      const floor = st.data?.floor;
      const byId = new Map((ps.data ?? []).map((x) => [x.id, x]));
      let count = 0;
      let diff = 0n;
      for (const c of cs.data ?? []) {
        if (!isOpen(c)) continue;
        const person = byId.get(c.personId);
        if (!person) continue;
        const g = gradeOn(person, c.date);
        if (g !== grade) continue;
        const before = claimDue(c, current, g, floor, late);
        const after = claimDue(c, candidate, g, floor, late);
        if (before === after) continue;
        count++;
        diff += (after === 'n/a' ? 0n : hundredths(after)) - (before === 'n/a' ? 0n : hundredths(before));
      }
      setResult({ count, diff: format(diff) });
    } catch {
      setError(true);
    } finally {
      setBusy(false);
    }
  };

  return (
    <form
      data-testid="rate-preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        void preview();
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
          {gradeCodes.map((g) => (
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
          inputMode="decimal"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            clear();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rate-preview" disabled={busy}>
        Preview
      </button>
      {result && (
        <p>
          Would change <span data-testid="rate-preview-count">{result.count}</span> claim(s), by{' '}
          <span data-testid="rate-preview-diff">{result.diff}</span>
        </p>
      )}
      {error && (
        <p role="alert" data-testid="rate-preview-error">
          A rate is a percent of 0.00 or more, with at most two decimals.
        </p>
      )}
    </form>
  );
}

function DueHead({ user }: { sheetId: string; user: string }) {
  const showDue = useColumnShown(user, 'due-total');
  const showExcess = useColumnShown(user, 'excess');
  return (
    <>
      {showDue && <th>Due total</th>}
      {showExcess && <th>Excess</th>}
    </>
  );
}

function PersonDueTotal({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showDue = useColumnShown(user, 'due-total');
  const showExcess = useColumnShown(user, 'excess');
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const cap = useSettings(sheetId).data?.cap;
  const people = usePeople(sheetId);
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  const pools = usePools(sheetId);
  const sharing = { claims: claims.data ?? [], people: people.data ?? [], pools: pools.data };
  return (
    <>
      {showDue && <td data-testid="person-due-total">{personDueTotal(person, mine, rates.data, today, floor, late, cap, sharing)}</td>}
      {showExcess && <td data-testid="person-excess">{personExcess(person, mine, rates.data, today, floor, late, cap, sharing)}</td>}
    </>
  );
}

/** One person's (capped) due-total, as their row shows it; undefined when there is no person. */
export function usePersonDueTotal(sheetId: string, person: PersonView | undefined): string | undefined {
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const cap = useSettings(sheetId).data?.cap;
  const people = usePeople(sheetId);
  const pools = usePools(sheetId);
  if (!person) return undefined;
  const mine = (claims.data ?? []).filter((c) => c.personId === person.id);
  return personDueTotal(person, mine, rates.data, today, floor, late, cap, { claims: claims.data ?? [], people: people.data ?? [], pools: pools.data });
}

/** The sheet's due-total: everyone's (capped) due-total added up, skipping those with no rate, trimmed (see sumTrimmed). */
export function useSheetDueTotal(sheetId: string): string {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const cap = useSettings(sheetId).data?.cap;
  const pools = usePools(sheetId);
  const totals = (people.data ?? []).map((p) =>
    personDueTotal(p, (claims.data ?? []).filter((c) => c.personId === p.id), rates.data, today, floor, late, cap,
      { claims: claims.data ?? [], people: people.data ?? [], pools: pools.data }),
  );
  return sumTrimmed(totals);
}

/** The due-totals of the given people added up (n/a skipped, not trimmed); 0.00 for no one. */
export function usePeopleDueSum(sheetId: string, ids: number[] | undefined): string {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId);
  const today = useSheetToday(sheetId);
  const floor = useSettings(sheetId).data?.floor;
  const late = useLate(sheetId);
  const cap = useSettings(sheetId).data?.cap;
  const pools = usePools(sheetId);
  const chosen = new Set(ids ?? []);
  const cents = (people.data ?? [])
    .filter((p) => chosen.has(p.id))
    .map((p) =>
      personDueTotal(p, (claims.data ?? []).filter((c) => c.personId === p.id), rates.data, today, floor, late, cap,
        { claims: claims.data ?? [], people: people.data ?? [], pools: pools.data }),
    )
    .filter((v) => v !== 'n/a')
    .reduce((s, v) => s + hundredths(v), 0n);
  return format(cents);
}

function DueTotal({ sheetId }: { sheetId: string; user: string }) {
  const total = useSheetDueTotal(sheetId);
  return (
    <section data-testid="due-rollup">
      <p>
        Due total: <strong data-testid="rollup-due-total">{total}</strong>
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
