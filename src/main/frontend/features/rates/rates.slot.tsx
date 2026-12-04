import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { correctsAnother, countsLive, heldIdsOf, isOpen, sharePart, useClaims, type Claim } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { SheetView } from '../../slots/defs/sheetView';
import { gradeOn, usePeople, type Grade } from '../people/usePeople';
import { settingOn, useSettings } from '../access/useAccess';
import { useSheetToday } from '../sheet/useSheet';
import { hundredths, keepsFigure, keepsSettledDue, roundsHalfUp, useClaimDue, money, trimmedSum, useRateOf, useRates, useSetRate, useWithdrawRate } from './useRates';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/cutTotals.slot';
import { useGradeCodes } from '../grades/useGrades';

/**
 * Each grade's rate in force on the sheet's today (n/a when none applies), every rate set with its
 * from-date, to-date and version count, and the form that sets one.
 */
function Rates({ sheetId }: { sheetId: string }) {
  const rateOf = useRateOf(sheetId);
  const all = useRates(sheetId).data ?? [];
  const save = useSetRate(sheetId);
  const withdraw = useWithdrawRate(sheetId);
  const GRADES = useGradeCodes(sheetId);
  const submitOnce = useSubmitOnce(save);
  const [grade, setGrade] = useState<Grade>('A');
  const [rate, setRate] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    withdraw.reset();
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
              withdraw.reset();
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
              withdraw.reset();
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
              withdraw.reset();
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
              withdraw.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="rate-form-submit" disabled={save.isPending}>
          Set rate
        </button>
        {withdraw.isError && !save.isError && (
          <p role="alert" data-testid="rate-form-error">
            Only a steward may withdraw a rate.
          </p>
        )}
        {save.isError && (
          <p role="alert" data-testid="rate-form-error">
            Choose a grade, enter a rate of 0.00 or more with up to two decimals, a from-date as yyyy-mm-dd or blank, and a to-date as yyyy-mm-dd (not before the from-date) or blank.
          </p>
        )}
      </form>
      <RatePreview sheetId={sheetId} />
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
              <td data-testid={`rate-current-${g}`}><Fig v={rateOf(g) ?? 'n/a'} /></td>
            </tr>
          ))}
        </tbody>
      </table>
      <RateCalendar sheetId={sheetId} />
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
          {[...all]
            .sort((a, b) => a.grade.localeCompare(b.grade) || (a.from ?? '').localeCompare(b.from ?? ''))
            .map((r) => (
              <tr key={`${r.grade}-${r.from ?? 'start'}`} data-testid={`rate-row-${r.grade}-${r.from ?? 'start'}`}>
                <td data-testid="rate-grade">{r.grade}</td>
                <td data-testid="rate-from">{r.from ?? 'start'}</td>
                <td data-testid="rate-to">{r.to ?? ''}</td>
                <td data-testid="rate-pct"><Fig v={r.rate} /></td>
                <td data-testid="rate-version">{r.versions}</td>
                <td>
                  <button
                    type="button"
                    data-testid="rate-withdraw"
                    disabled={withdraw.isPending}
                    onClick={() => {
                      save.reset();
                      withdraw.reset();
                      withdraw.mutate({ grade: r.grade, from: r.from });
                    }}
                  >
                    Withdraw
                  </button>
                </td>
              </tr>
            ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * The rate calendar: for each grade and each month of the sheet's today's calendar year, the rate
 * in force on the first day of that month (n/a when none).
 */
function RateCalendar({ sheetId }: { sheetId: string }) {
  const rateOf = useRateOf(sheetId);
  const year = useSheetToday(sheetId).slice(0, 4);
  const GRADES = useGradeCodes(sheetId);
  const months = Array.from({ length: 12 }, (_, i) => `${year}-${String(i + 1).padStart(2, '0')}`);
  return (
    <table data-testid="rate-calendar">
      <thead>
        <tr>
          <th>Grade</th>
          {months.map((m) => (
            <th key={m}>{m}</th>
          ))}
        </tr>
      </thead>
      <tbody>
        {GRADES.map((g) => (
          <tr key={g}>
            <td>{g}</td>
            {months.map((m) => (
              <td key={m} data-testid={`rate-month-${g}-${m}`}>
                <Fig v={rateOf(g, `${m}-01`) ?? 'n/a'} />
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  );
}

/**
 * A preview of a rate for a grade: how many OPEN and PENDING claims of people on that grade (the
 * grade in force on the claim's date) would show a different due were the rate to apply to the
 * grade on every date, and the sum of the differences (new due minus current due). A claim bound
 * by a statement keeps its figure, so it does not change; a settled claim is not counted.
 * Nothing is saved.
 */
function RatePreview({ sheetId }: { sheetId: string }) {
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const people = peopleQuery.data ?? [];
  const claims = claimsQuery.data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const [grade, setGrade] = useState<Grade>('A');
  const GRADES = useGradeCodes(sheetId);
  const [pct, setPct] = useState('');
  const [result, setResult] = useState<{ count: number; diff: bigint } | null>(null);
  const [error, setError] = useState(false);

  // a result worked out from claims or people since re-read is out of date: it is cleared
  const [basis, setBasis] = useState(() => [peopleQuery.dataUpdatedAt, claimsQuery.dataUpdatedAt]);
  if (basis[0] !== peopleQuery.dataUpdatedAt || basis[1] !== claimsQuery.dataUpdatedAt) {
    setBasis([peopleQuery.dataUpdatedAt, claimsQuery.dataUpdatedAt]);
    setResult(null);
  }

  const preview = () => {
    setResult(null);
    setError(false);
    const rate = pct.trim();
    // a rate that is not a percent of 0.00 or more with up to two decimals is refused
    if (!/^\d+(\.\d{1,2})?$/.test(rate)) {
      setError(true);
      return;
    }
    const candidate = money(hundredths(rate));
    let count = 0;
    let diff = 0n;
    for (const c of claims) {
      if (!isOpen(c)) continue;
      const person = people.find((p) => p.id === c.personId);
      const g = gradeOn(person, c.date);
      if (g !== grade) continue;
      const now = dueOfClaim(c, g);
      const next = dueOfClaim(c, g, () => candidate);
      if (now === next) continue;
      count += 1;
      diff += (next ?? 0n) - (now ?? 0n);
    }
    const shown = { count, diff };
    // the old count is gone while the preview runs
    setTimeout(() => setResult(shown), 0);
  };

  return (
    <div data-testid="rate-preview-panel">
      <label>
        Preview grade{' '}
        <select
          data-testid="rate-preview-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            setError(false);
            setResult(null);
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
          data-testid="rate-preview-pct"
          placeholder="0.00"
          value={pct}
          onChange={(e) => {
            setPct(e.target.value);
            setError(false);
            setResult(null);
          }}
        />
      </label>{' '}
      <button type="button" data-testid="rate-preview" onClick={preview}>
        Preview
      </button>
      {result !== null && (
        <span>
          {' '}
          Claims changed: <strong data-testid="rate-preview-count">{result.count}</strong>, difference:{' '}
          <strong data-testid="rate-preview-diff"><Fig v={money(result.diff)} /></strong>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="rate-preview-error">
          Enter a rate of 0.00 or more with up to two decimals.
        </p>
      )}
    </div>
  );
}

/** A share part a person holds of another person's claim (in hundredths), with the claim it is of. */
type HeldPart = { claim: Claim; part: bigint };

/** n / d (d > 0) in whole units, rounded half up or half to even. */
function roundDiv(n: bigint, d: bigint, halfUp: boolean): bigint {
  const neg = n < 0n;
  const a = neg ? -n : n;
  let q = a / d;
  const r = a % d;
  if (r * 2n > d || (r * 2n === d && (halfUp || q % 2n === 1n))) q += 1n;
  return neg ? -q : q;
}

/**
 * A holder's part of a claim in hundredths, given the claim's due shown (null: n/a): for a settled
 * claim (its parts frozen), its kept due times their share divided by 100, rounded half to even; else
 * the claim's amount times their share divided by 100, times the rate of the holder's own grade in
 * force on the claim's date divided by 100, rounded like the claim. Null when the holder's grade has
 * no rate then (the part counts as 0.00).
 */
function useSharePart(sheetId: string): (c: Claim, share: { personId: number; share: string }, due: bigint | null) => bigint | null {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rateOf = useRateOf(sheetId);
  const settings = useSettings(sheetId).data;
  const today = useSheetToday(sheetId);
  const policyDate = settings?.policyDate ?? today;
  return (c, s, due) => {
    if (keepsSettledDue(c)) return due === null ? null : sharePart(due, s.share);
    const holder = people.find((p) => p.id === s.personId);
    if (!holder) return null;
    const rate = rateOf(gradeOn(holder, c.date), c.date, c.id);
    if (rate === null) return null;
    const corrected =
      c.corrects == null ? undefined : claims.find((o) => o.personId === c.personId && o.number === c.corrects)?.date;
    const halfUp = roundsHalfUp(c, policyDate, corrected, settings);
    // hundredths: amount(h) * share(h) * rate(h) / 100^4
    return roundDiv(hundredths(c.amount) * hundredths(s.share) * hundredths(rate), 100000000n, halfUp);
  };
}

/** The part of a claim's due (hundredths) its own person keeps: the due less every holder's part (n/a ones 0.00). */
function useOwnPart(sheetId: string): (c: Claim, due: bigint) => bigint {
  const partOf = useSharePart(sheetId);
  return (c, due) => (c.shares ?? []).reduce((own, s) => own - (partOf(c, s, due) ?? 0n), due);
}

/**
 * The parts each person holds of other people's claims that count live for their own person: for
 * each holder, their {@link useSharePart} (parts at no rate are held by no one).
 */
function useHeldParts(sheetId: string): (personId: number) => HeldPart[] {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const partOf = useSharePart(sheetId);
  const byHolder = new Map<number, HeldPart[]>();
  const owners = new Map<number, Person>(people.map((p) => [p.id, p]));
  for (const c of claims) {
    if (!c.shares || c.shares.length === 0) continue;
    const owner = owners.get(c.personId);
    if (!owner) continue;
    if (!countsLive(c, heldIdsOf([owner]))) continue;
    const due = dueOfClaim(c, gradeOn(owner, c.date));
    for (const s of c.shares) {
      const part = partOf(c, s, due);
      if (part === null) continue;
      const list = byHolder.get(s.personId) ?? [];
      list.push({ claim: c, part });
      byHolder.set(s.personId, list);
    }
  }
  return (personId) => byHolder.get(personId) ?? [];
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
  const heldOf = useHeldParts(sheetId);
  const ownPart = useOwnPart(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const grade = person?.grade ?? '';
    const held = heldOf(personId);
    // a hold leaves a claim in every total; only a reached retirement takes unbound OPEN claims out
    const heldIds = heldIdsOf(person ? [person] : []);
    const mine = claims.filter((c) => c.personId === personId && countsLive(c, heldIds));
    const keptFigure = mine.some(
      (c) =>
        keepsFigure(c) ||
        (gradeOn(person, c.date) !== grade && dueOfClaim(c, gradeOn(person, c.date)) !== null) ||
        (c.date <= today && dueOfClaim(c, gradeOn(person, c.date)) !== null),
    );
    if (rateOf(grade) === null && !keptFigure && held.length === 0) return null;
    const own = mine.reduce((sum, c) => {
      const due = dueOfClaim(c, gradeOn(person, c.date));
      return sum + (due === null ? 0n : ownPart(c, due));
    }, 0n);
    return held.reduce((sum, h) => sum + h.part, own);
  };
}

/**
 * A person's cap in hundredths: the one in force on the date of their latest claim that counts
 * (with none, on the sheet's today); null when none is in force then.
 */
function useCapOf(sheetId: string): (personId: number) => bigint | null {
  const settings = useSettings(sheetId).data;
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const heldIds = heldIdsOf(person ? [person] : []);
    let latest: string | null = null;
    for (const c of claims) {
      if (c.personId === personId && countsLive(c, heldIds) && (latest === null || c.date > latest)) latest = c.date;
    }
    const date = latest ?? today;
    const cap = date ? settingOn(settings, 'cap', date, null) : null;
    // recorded with two decimals; blank is none
    return cap === null || cap.trim() === '' ? null : hundredths(cap);
  };
}

/**
 * The most a person's due-total may be, in hundredths: their cap (see {@link useCapOf}) less their
 * cut total (not below 0.00); null when no cap is in force for them.
 */
function useRoom(sheetId: string): (personId: number) => bigint | null {
  const capOf = useCapOf(sheetId);
  const cutOf = useCutTotals(sheetId);
  return (personId) => {
    const cap = capOf(personId);
    if (cap === null) return null;
    const room = cap - cutOf(personId);
    return room > 0n ? room : 0n;
  };
}

/**
 * A person's due-total in hundredths, as everything that adds due-totals up uses it: the sum of
 * their figures (see {@link useUncappedDueTotals}), at most the sheet's cap less their cut total
 * (not below 0.00); n/a is not capped.
 */
export function useDueTotals(sheetId: string): (personId: number) => bigint | null {
  const uncapped = useUncappedDueTotals(sheetId);
  const roomOf = useRoom(sheetId);
  return (personId) => {
    const due = uncapped(personId);
    const room = roomOf(personId);
    return due !== null && room !== null && due > room ? room : due;
  };
}

/**
 * A person's excess in hundredths: how far the sum of their figures is above the cap less their
 * cut total (not below 0.00); 0 otherwise (and for n/a).
 */
export function useExcess(sheetId: string): (personId: number) => bigint {
  const uncapped = useUncappedDueTotals(sheetId);
  const roomOf = useRoom(sheetId);
  return (personId) => {
    const due = uncapped(personId);
    const room = roomOf(personId);
    return due !== null && room !== null && due > room ? due - room : 0n;
  };
}

function DueTotalHead({ sheetId }: { sheetId: string }) {
  const showDue = useColumnShown(sheetId, 'due-total');
  const showExcess = useColumnShown(sheetId, 'excess');
  return (
    <>
      {showDue && <th>Due</th>}
      {showExcess && <th>Excess</th>}
    </>
  );
}

/** The person's due-total (their claims' rounded figures added up, at most the cap less their cut total; n/a as above) and their excess over that. */
function PersonDueTotal({ sheetId, personId }: { sheetId: string; personId: number }) {
  const due = useDueTotals(sheetId)(personId);
  const excess = useExcess(sheetId)(personId);
  const showDue = useColumnShown(sheetId, 'due-total');
  const showExcess = useColumnShown(sheetId, 'excess');
  return (
    <>
      {showDue && <td data-testid="person-due-total"><Fig v={due === null ? 'n/a' : money(due)} /></td>}
      {showExcess && <td data-testid="person-excess"><Fig v={money(excess)} /></td>}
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
      Due total: <strong data-testid="rollup-due-total"><Fig v={money(total)} /></strong>
    </p>
  );
}

/** A person's settled-total and open-total in hundredths: the dues shown of their SETTLED, and of
 *  their OPEN and PENDING, claims that count live (n/a ones add nothing). Together they make the
 *  uncapped due-total. */
export function useSplitTotals(
  sheetId: string,
): (personId: number) => { settled: bigint; open: bigint; scoreSettled: bigint } {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);
  const heldOf = useHeldParts(sheetId);
  const ownPart = useOwnPart(sheetId);
  return (personId) => {
    const person = people.find((p) => p.id === personId);
    const heldIds = heldIdsOf(person ? [person] : []);
    let settled = 0n;
    let open = 0n;
    // the score's settled figures leave out corrections (claims that correct another)
    let scoreSettled = 0n;
    for (const c of claims) {
      if (c.personId !== personId || !countsLive(c, heldIds)) continue;
      const shown = dueOfClaim(c, gradeOn(person, c.date));
      const due = shown === null ? 0n : ownPart(c, shown);
      if (c.status === 'SETTLED') {
        settled += due;
        if (!correctsAnother(c)) scoreSettled += due;
      } else if (isOpen(c)) open += due;
    }
    // the parts they hold of other people's claims count the same way
    for (const { claim: c, part } of heldOf(personId)) {
      if (c.status === 'SETTLED') {
        settled += part;
        if (!correctsAnother(c)) scoreSettled += part;
      } else if (isOpen(c)) open += part;
    }
    return { settled, open, scoreSettled };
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
      <td data-testid="person-settled-total"><Fig v={money(settled)} /></td>
      <td data-testid="person-open-total"><Fig v={money(open)} /></td>
    </>
  );
}

/** The sheet's settled-total and open-total: everyone's added up, leaving out the single highest
 *  and lowest when three or more people have a figure. */
function SheetSplitTotals({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const splitOf = useSplitTotals(sheetId);
  const all = people.map((p) => splitOf(p.id));
  return (
    <p>
      Settled total: <strong data-testid="rollup-settled-total"><Fig v={money(trimmedSum(all.map((t) => t.settled)))} /></strong>,
      open total: <strong data-testid="rollup-open-total"><Fig v={money(trimmedSum(all.map((t) => t.open)))} /></strong>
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
