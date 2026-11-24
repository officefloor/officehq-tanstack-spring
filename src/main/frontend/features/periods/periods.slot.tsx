import { Fragment, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { countsAsOf, statusAsOf, useClaims } from '../claims/claims';
import type { Claim } from '../claims/claims';
import { usePeople } from '../people/people';
import type { Person } from '../people/people';
import { countingFigure, hundredths, showHundredths, useFloor, useRateOn } from '../rates/rates';
import type { FloorOn } from '../rates/rates';
import type { RateOn } from '../rates/rates';
import { useLate, withLate } from '../terms/terms';
import type { Late } from '../terms/terms';
import { fiscalYearOf, useSettings } from '../roles/roles';
import { periodOf, periodsKey, usePeriods } from './periods';
import type { Period } from './periods';

type Fields = { name: string; from: string; to: string; cap: string };
const EMPTY: Fields = { name: '', from: '', to: '', cap: '' };

/** An open period's due-total (a closed one shows the total fixed at closing): the figures (with late charges) of the
 *  claims that count whose due-by falls in it — the sum of every person's {@link personPeriodDue}. */
export function periodDue(period: Period, claims: Claim[], people: Person[], rate: RateOn, floor: FloorOn, late: Late): bigint {
  return people.reduce((acc, p) => acc + personPeriodDue(period, p, claims, rate, floor, late), 0n);
}

/** How many claims belong to a period — those whose due-by falls in it — leaving out VOID and DELETED ones. */
export function periodClaimsCount(period: Period, claims: Claim[]): number {
  return claims.filter(
    (c) => c.dueBy >= period.from && c.dueBy <= period.to && c.status !== 'VOID' && c.status !== 'DELETED',
  ).length;
}

/** A person's live due-total for a period: the figures (with late charges, as shown now) of their claims whose due-by falls in it that
 *  counted at the end of the period's last day — by the status each then had ({@link countsAsOf}). */
export function personPeriodDue(period: Period, person: Person, claims: Claim[], rate: RateOn, floor: FloorOn, late: Late): bigint {
  let total = 0n;
  for (const c of claims) {
    if (c.personId !== person.id || c.dueBy < period.from || c.dueBy > period.to) continue;
    if (!countsAsOf(c, person, period.to)) continue;
    total += withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor) ?? 0n;
  }
  return total;
}

/** A person's carried figure for a period: the figures (with late charges, as shown now) of their claims that count
 *  whose due-by falls in a period ending before this one starts, and that were still OPEN or PENDING at the end of this
 *  period's last day — by the status log ({@link statusAsOf}), as the period figures count — plus their opening balance
 *  for the period. */
export function personPeriodCarried(
  period: Period,
  periods: Period[],
  person: Person,
  claims: Claim[],
  rate: RateOn,
  floor: FloorOn,
  late: Late,
): bigint {
  const opening = period.personOpenings?.[String(person.id)];
  let total = opening ? hundredths(opening) : 0n;
  for (const c of claims) {
    if (c.personId !== person.id) continue;
    const own = periodOf(periods, c.dueBy);
    if (!own || own.to >= period.from) continue;
    const status = statusAsOf(c, period.to);
    if (status !== 'OPEN' && status !== 'PENDING') continue;
    if (!countsAsOf(c, person, period.to)) continue;
    total += withLate(c, countingFigure(c, person, rate, late.roundsBy), late, floor) ?? 0n;
  }
  return total;
}

/** A period's closed flag (yes, soft or no) and the buttons that close, soft-close, reopen, lock and unlock it; a refused action shows an error. */
function PeriodClose({ sheetId, user, period }: { sheetId: string; user: string; period: Period }) {
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const close = useMutation({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/close`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not close a period.'
          : 'That period could not be closed.',
      ),
  });
  const softClose = useMutation({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/soft-close`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not close a period.'
          : 'That period could not be soft-closed.',
      ),
  });
  const reopen = useMutation({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/reopen`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Your role may not reopen a period.'
          : 'That period could not be reopened.',
      ),
  });
  const lockAction = (action: 'lock' | 'unlock') => ({
    mutationFn: () =>
      postJson<Period>(
        `/api/sheets/${encodeURIComponent(sheetId)}/periods/${encodeURIComponent(period.name)}/${action}`,
        { user },
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e: Error) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? `Only a steward may ${action} a period.`
          : action === 'lock'
            ? 'That period is already locked.'
            : 'That period is not locked.',
      ),
  });
  const lock = useMutation(lockAction('lock'));
  const unlock = useMutation(lockAction('unlock'));
  return (
    <>
      <td data-testid="period-closed">{period.closed ? 'yes' : period.soft ? 'soft' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="period-close"
          disabled={close.isPending || period.closed}
          onClick={() => {
            setError('');
            once(() => close.mutateAsync());
          }}
        >
          Close
        </button>{' '}
        <button
          type="button"
          data-testid="period-soft-close"
          disabled={softClose.isPending}
          onClick={() => {
            setError('');
            once(() => softClose.mutateAsync());
          }}
        >
          Soft close
        </button>{' '}
        <button
          type="button"
          data-testid="period-reopen"
          disabled={reopen.isPending}
          onClick={() => {
            setError('');
            once(() => reopen.mutateAsync());
          }}
        >
          Reopen
        </button>{' '}
        <button
          type="button"
          data-testid="period-lock"
          disabled={lock.isPending}
          onClick={() => {
            setError('');
            once(() => lock.mutateAsync());
          }}
        >
          Lock
        </button>{' '}
        <button
          type="button"
          data-testid="period-unlock"
          disabled={unlock.isPending}
          onClick={() => {
            setError('');
            once(() => unlock.mutateAsync());
          }}
        >
          Unlock
        </button>
        {error && (
          <span role="alert" data-testid="period-error">
            {error}
          </span>
        )}
      </td>
    </>
  );
}

/** A steward rolls a fiscal year over: the next year's periods are generated and each person's open figure at the
 *  old year's end is carried into the new year's first period as an opening balance. Shows how many periods it made. */
function Rollover({ sheetId, user }: { sheetId: string; user: string }) {
  const [year, setYear] = useState('');
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const rollover = useMutation({
    mutationFn: (y: number) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/rollover`, { user, year: y }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only a steward may roll the year over.'
          : e instanceof HttpError && e.status === 409
            ? 'That fiscal year has no periods.'
            : 'The year could not be rolled over.',
      ),
  });

  const undo = useMutation({
    mutationFn: () =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/rollover/undo`, { user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'Only the steward who made the last rollover may undo it.'
          : e instanceof HttpError && e.status === 409
            ? 'The last rollover can no longer be undone: it is gone, from another day, or a claim belongs to one of its periods.'
            : 'The rollover could not be undone.',
      ),
  });

  const undoLast = () => {
    setError('');
    setMade(null);
    once(() => undo.mutateAsync());
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setMade(null);
    const y = year.trim();
    if (!/^\d{4}$/.test(y) || Number(y) < 1 || Number(y) > 9998) {
      setError('Enter the fiscal year as a four-digit year (yyyy).');
      return;
    }
    once(() => rollover.mutateAsync(Number(y)));
  };

  return (
    <form data-testid="rollover-form" onSubmit={submit}>
      <label>
        Roll over FY{' '}
        <input
          data-testid="rollover-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={year}
          onChange={(e) => {
            setYear(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="rollover" disabled={rollover.isPending}>
        Roll year over
      </button>{' '}
      <button type="button" data-testid="rollover-undo" disabled={undo.isPending} onClick={undoLast}>
        Undo last rollover
      </button>{' '}
      <span>
        made <span data-testid="rollover-made">{made ?? ''}</span>
      </span>
      {error && (
        <p role="alert" data-testid="rollover-error">
          {error}
        </p>
      )}
    </form>
  );
}

/** The form that generates a period per calendar month between two dates, or for the twelve months of a
 *  fiscal year, showing how many it made. */
function GeneratePeriods({ sheetId, user }: { sheetId: string; user: string }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [fyYear, setFyYear] = useState('');
  const [qYear, setQYear] = useState('');
  const [made, setMade] = useState<number | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const generate = useMutation({
    mutationFn: (f: { from: string; to: string }) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate`, {
        user,
        from: f.from === '' ? null : f.from,
        to: f.to,
      }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 400
          ? 'The to-date must be on or after the from-date.'
          : 'The periods could not be generated.',
      ),
  });

  const generateFy = useMutation({
    mutationFn: (year: number) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate-fy`, { user, year }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: () => setError('The fiscal year\'s periods could not be generated.'),
  });

  const generateQuarters = useMutation({
    mutationFn: (year: number) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/generate-quarters`, {
        user,
        year,
      }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setMade(r.made);
    },
    onError: () => setError('The quarterly periods could not be generated.'),
  });

  const submitQuarters = () => {
    setError('');
    setMade(null);
    const year = qYear.trim();
    if (!/^\d{4}$/.test(year) || Number(year) < 1) {
      setError('Enter the year as a four-digit year (yyyy).');
      return;
    }
    once(() => generateQuarters.mutateAsync(Number(year)));
  };

  const submitFy = () => {
    setError('');
    setMade(null);
    const year = fyYear.trim();
    if (!/^\d{4}$/.test(year) || Number(year) < 1) {
      setError('Enter the fiscal year as a four-digit year (yyyy).');
      return;
    }
    once(() => generateFy.mutateAsync(Number(year)));
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    setMade(null);
    if (to === '') {
      setError('Enter a to-date.');
      return;
    }
    if (from !== '' && to < from) {
      setError('The to-date must be on or after the from-date.');
      return;
    }
    once(() => generate.mutateAsync({ from, to }));
  };

  return (
    <form data-testid="period-generate-form" onSubmit={submit}>
      <label>
        From{' '}
        <input
          type="date"
          data-testid="period-generate-from"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <label>
        To{' '}
        <input
          type="date"
          data-testid="period-generate-to"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="period-generate" disabled={generate.isPending}>
        Generate monthly periods
      </button>{' '}
      <label>
        Fiscal year FY{' '}
        <input
          data-testid="period-generate-fy-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={fyYear}
          onChange={(e) => {
            setFyYear(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="button" data-testid="period-generate-fy" disabled={generateFy.isPending} onClick={submitFy}>
        Generate fiscal year
      </button>{' '}
      <label>
        Quarters of{' '}
        <input
          data-testid="period-generate-quarters-year"
          inputMode="numeric"
          placeholder="yyyy"
          value={qYear}
          onChange={(e) => {
            setQYear(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="period-generate-quarters"
        disabled={generateQuarters.isPending}
        onClick={submitQuarters}
      >
        Generate quarters
      </button>{' '}
      <span>
        made <span data-testid="period-generated">{made ?? ''}</span>
      </span>
      {error && (
        <p role="alert" data-testid="period-generate-error">
          {error}
        </p>
      )}
    </form>
  );
}

/** The sheet's periods with each one's due-total, and the form that adds one. */
function Periods({ sheetId, user }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  const fiscalStart = useSettings(sheetId).data?.fiscalStartMonth ?? 1;
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const save = useMutation({
    mutationFn: (f: Fields) =>
      postJson<Period>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`, {
        user,
        name: f.name.trim(),
        from: f.from === '' ? null : f.from,
        to: f.to,
        cap: f.cap.trim() === '' ? null : Number(f.cap.trim()),
      }),
    onSuccess: async () => {
      setFields(EMPTY);
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That period name is in use, or its dates overlap another period.'
          : 'That period could not be added.',
      ),
  });

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!/^\S+$/.test(fields.name.trim())) {
      setError('Enter a name with no spaces.');
      return;
    }
    if (fields.to === '') {
      setError('Enter a to-date.');
      return;
    }
    if (fields.from !== '' && fields.to < fields.from) {
      setError('The to-date must be on or after the from-date.');
      return;
    }
    const cap = fields.cap.trim();
    if (cap !== '' && (!/^\d+$/.test(cap) || Number(cap) < 1)) {
      setError('Enter a cap as a whole number of at least 1, or leave it blank.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  return (
    <section data-testid="periods-panel">
      <h2>Periods</h2>
      <form data-testid="period-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input data-testid="period-form-name" value={fields.name} onChange={(e) => change({ name: e.target.value })} />
        </label>{' '}
        <label>
          From{' '}
          <input type="date" data-testid="period-form-from" value={fields.from} onChange={(e) => change({ from: e.target.value })} />
        </label>{' '}
        <label>
          To{' '}
          <input type="date" data-testid="period-form-to" value={fields.to} onChange={(e) => change({ to: e.target.value })} />
        </label>{' '}
        <label>
          Cap{' '}
          <input inputMode="numeric" data-testid="period-form-cap" value={fields.cap} onChange={(e) => change({ cap: e.target.value })} />
        </label>{' '}
        <button type="submit" data-testid="period-form-submit" disabled={save.isPending}>
          Add period
        </button>
        {error && (
          <p role="alert" data-testid="period-form-error">
            {error}
          </p>
        )}
      </form>
      <GeneratePeriods sheetId={sheetId} user={user} />
      <Rollover sheetId={sheetId} user={user} />
      <table data-testid="period-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>From</th>
            <th>To</th>
            <th>Due total</th>
            <th>Closed</th>
            <th></th>
            <th>Fiscal year</th>
            <th>Cap</th>
            <th>Locked</th>
            <th>Claims</th>
          </tr>
        </thead>
        <tbody>
          {periods.map((p) => (
            <tr key={p.id} data-testid={`period-row-${p.name}`}>
              <td data-testid="period-name">{p.name}</td>
              <td data-testid="period-from">{p.from}</td>
              <td data-testid="period-to">{p.to}</td>
              <td data-testid="period-due-total">
                {p.closedTotal ?? showHundredths(periodDue(p, claims, people, rate, floor, late))}
              </td>
              <PeriodClose sheetId={sheetId} user={user} period={p} />
              <td data-testid="period-fy">{fiscalYearOf(p.from, fiscalStart)}</td>
              <td data-testid="period-cap">{p.cap ?? ''}</td>
              <td data-testid="period-locked">{p.locked ? 'yes' : 'no'}</td>
              <td data-testid="period-claims-count">{periodClaimsCount(p, claims)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/** The period a claim's due-by falls in (blank when none), and whether it was a late entry. */
function ClaimPeriod({ sheetId, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const periods = usePeriods(sheetId).data ?? [];
  return (
    <span>
      period <span data-testid="claim-period">{periodOf(periods, claim.dueBy)?.name ?? ''}</span>{' '}
      late entry <span data-testid="claim-late-entry">{claim.lateEntry ? 'yes' : 'no'}</span>
    </span>
  );
}

/** A person's due-total shown for a period: fixed at closing while the period is closed or soft-closed (0.00 for a
 *  person added after), else live. */
export function personPeriodShown(period: Period, person: Person, claims: Claim[], rate: RateOn, floor: FloorOn, late: Late): string {
  if (period.closed || period.soft) return period.personTotals[String(person.id)] ?? '0.00';
  return showHundredths(personPeriodDue(period, person, claims, rate, floor, late));
}

/** A person's carried figure shown for a period: fixed at closing while the period is closed or soft-closed (0.00 for
 *  a person added after), else live. */
export function personCarriedShown(
  period: Period,
  periods: Period[],
  person: Person,
  claims: Claim[],
  rate: RateOn,
  floor: FloorOn,
  late: Late,
): string {
  if (period.closed || period.soft) return period.personCarried?.[String(person.id)] ?? '0.00';
  return showHundredths(personPeriodCarried(period, periods, person, claims, rate, floor, late));
}

/** A header cell per period on the sheet. */
function PeriodsHead({ sheetId }: { sheetId: string; user: string }) {
  const periods = usePeriods(sheetId).data ?? [];
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <th>{p.name} due</th>
          <th>{p.name} carried</th>
        </Fragment>
      ))}
    </>
  );
}

/** The person's due-total and carried figure for every period on the sheet. */
function PersonPeriods({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const periods = usePeriods(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  return (
    <>
      {periods.map((p) => (
        <Fragment key={p.id}>
          <td data-testid={`person-period-${p.name}-due-total`}>{personPeriodShown(p, person, claims, rate, floor, late)}</td>
          <td data-testid={`person-period-${p.name}-carried`}>
            {personCarriedShown(p, periods, person, claims, rate, floor, late)}
          </td>
        </Fragment>
      ))}
    </>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 32, Component: PeriodsHead }),
  PersonRow.fill({ order: 32, Component: PersonPeriods }),
  SheetMain.fill({ order: 6, Component: Periods }),
  ClaimRow.fill({ order: 15, Component: ClaimPeriod }),
];
