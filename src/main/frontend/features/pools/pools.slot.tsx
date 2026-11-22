import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { dueKey } from '../due/due';
import { usePeople } from '../people/people';
import { usePeriods } from '../periods/periods';
import type { Period } from '../periods/periods';
import { useSheetToday } from '../sheet/today';
import { cutAsOf, cutsShown as showsCuts, hundredths, usePoolsAsOf, memberRetired, poolTotal, MAX_POOL_DEPTH, poolMembersPath, poolsKey, poolsPath, POOL_PREFIX, SHARE, usePools } from './pools';
import type { Pool, PoolMember } from './pools';

/** A member's cut as it stood at the end of a period (its to-date as the sheet's today); empty when none. */
function LivePeriodCut({ sheet, pool, member, period, to }: { sheet: string; pool: string; member: PoolMember; period: string; to: string }) {
  const then = usePoolsAsOf(sheet, to);
  const cut = then.data ? cutAsOf(then.data, pool, member) : '';
  return <PeriodCutCell period={period} cut={cut} />;
}

/** A member's cut for a period: as fixed when the period was closed or soft-closed, else live as it
 *  stood at the period's end. */
function PeriodCut({ sheet, pool, member, period }: { sheet: string; pool: string; member: PoolMember; period: Period }) {
  if (period.closed || period.softClosed) {
    return <PeriodCutCell period={period.name} cut={member.fixedCuts?.[String(period.id)] ?? ''} />;
  }
  return <LivePeriodCut sheet={sheet} pool={pool} member={member} period={period.name} to={period.to} />;
}

function PeriodCutCell({ period, cut }: { period: string; cut: string }) {
  return (
    <>
      {' '}
      ({period}: <span data-testid={`pool-cut-${period}`}>{cut}</span>)
    </>
  );
}

/** Hundredths of a percent from a two-decimal share. */
const cents = hundredths;

/** One pool: its members with their shares, its total share and balance, and a form to add a member. */
/** Why a pool may not take another as a member (null: it may). */
function poolMemberRefusal(all: Pool[], pool: Pool, inner: string): string | null {
  const byName = new Map(all.map((p) => [p.name, p]));
  const parentOf = new Map<string, string>();
  for (const p of all) for (const m of p.members) if (m.pool !== null) parentOf.set(m.pool, p.name);
  if (!byName.has(inner)) return 'There is no such pool.';
  if (byName.get(inner)!.crew) return `${inner} is a crew; it cannot be a member of a pool.`;
  if (inner === pool.name) return 'A pool cannot contain itself.';
  if (parentOf.has(inner)) return `${inner} is already a member of a pool.`;
  let above = 0;
  for (let at: string | undefined = pool.name; at !== undefined && above <= MAX_POOL_DEPTH * 2; at = parentOf.get(at)) {
    if (at === inner) return 'A pool cannot contain itself through a chain of pools.';
    above++;
  }
  const height = (name: string, depth: number): number =>
    depth > MAX_POOL_DEPTH * 2
      ? depth
      : 1 + Math.max(0, ...(byName.get(name)?.members ?? []).filter((m) => m.pool !== null).map((m) => height(m.pool!, depth + 1)));
  if (above + height(inner, 0) > MAX_POOL_DEPTH) return `A chain of pools is at most ${MAX_POOL_DEPTH} deep.`;
  return null;
}

function PoolRow({ user, sheet, pool, all }: { user: string; sheet: string; pool: Pool; all: Pool[] }) {
  const people = usePeople(sheet);
  const periods = usePeriods(sheet);
  const today = useSheetToday(sheet);
  // the periods ended by the sheet's today, and every closed or soft-closed one: each member shows its
  // cut as fixed at the close, else as it stood at the period's end
  const ended = today === undefined ? [] : (periods.data ?? []).filter((p) => p.closed || p.softClosed || p.to <= today);
  const queryClient = useQueryClient();
  const [personId, setPersonId] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

  // a member's retirement as the people list now has it, so retiring someone shows here at once
  const retired = (m: Pool['members'][number]) => memberRetired(m, people.data);
  const total = poolTotal(pool, people.data);
  // the cuts as the server worked them out, shown only while the pool is still balanced here too
  const cutsShown = showsCuts(pool, people.data);

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (body: { personId: number | null; memberPool: string | null; share: string; from: string | null; to: string | null }) =>
      postJson<Pool[]>(poolMembersPath(sheet, pool.name), { user, ...body }),
    onSuccess: (saved) => {
      queryClient.setQueryData(poolsKey(sheet), saved);
      // cuts count against the cap, so the due figures move with them
      void queryClient.invalidateQueries({ queryKey: dueKey(sheet) });
      void queryClient.invalidateQueries({ queryKey: [...poolsKey(sheet), 'asof'] });
      setPersonId('');
      setShare('');
      setFrom('');
      setTo('');
    },
    onError: () => setError('That member could not be added; they may already be in the pool, the pool chain may not allow it, or the share is not allowed.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const s = share.trim();
    if (personId === '') {
      setError('Choose a person or a pool.');
      return;
    }
    const inner = personId.startsWith(POOL_PREFIX) ? personId.slice(POOL_PREFIX.length) : null;
    if (inner === null && pool.members.some((m) => String(m.personId) === personId)) {
      setError('That person is already in the pool.');
      return;
    }
    if (inner !== null) {
      const why = poolMemberRefusal(all, pool, inner);
      if (why !== null) {
        setError(why);
        return;
      }
    }
    if (!SHARE.test(s) || cents(s) <= 0 || cents(s) > 10000) {
      setError('A share is a percent more than 0.00 and at most 100.00, with at most two decimals.');
      return;
    }
    const f = from.trim() === '' ? null : from.trim();
    const t = to.trim() === '' ? null : to.trim();
    if (f !== null && t !== null && t < f) {
      setError('A to-date may not be before the from-date.');
      return;
    }
    if (!once.take()) return;
    const dates = { from: f, to: t };
    add.mutate(
      inner === null
        ? { personId: Number(personId), memberPool: null, share: s, ...dates }
        : { personId: null, memberPool: inner, share: s, ...dates },
    );
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong>{pool.name}</strong> — total share <span data-testid="pool-total-share">{(total / 100).toFixed(2)}</span>
      {', balanced '}
      <span data-testid="pool-balanced">{total === 10000 ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li
            key={m.pool !== null ? `pool-${m.pool}` : m.personId}
            data-testid={m.pool !== null ? `pool-member-${pool.name}-pool-${m.pool}` : `pool-member-${pool.name}-${m.personId}`}
          >
            <span>{m.pool !== null ? `pool ${m.pool}` : m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>%{retired(m) ? ' (retired)' : ''}
            {m.from !== null || m.to !== null ? ` (${m.from ?? '…'} to ${m.to ?? '…'})` : ''}
            {m.current ? '' : ' (not current)'}{' '}
            — cut <span data-testid="pool-cut">{cutsShown && m.current ? m.cut : ''}</span>
            {ended.map((p) => (
              <PeriodCut key={p.id} sheet={sheet} pool={pool.name} member={m} period={p} />
            ))}
          </li>
        ))}
      </ul>
      {!pool.crew && (
      <form onSubmit={submit}>
        <select
          data-testid="pool-member-select"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a person or a pool</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
          {all.filter((p) => !p.crew).map((p) => (
            <option key={`pool-${p.name}`} value={POOL_PREFIX + p.name}>
              {POOL_PREFIX + p.name}
            </option>
          ))}
        </select>{' '}
        <input
          data-testid="pool-member-share"
          placeholder="Share %"
          value={share}
          onChange={(e) => {
            setShare(e.target.value);
            setError('');
          }}
        />{' '}
        <input
          type="date"
          data-testid="pool-member-from"
          aria-label="From"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />{' '}
        <input
          type="date"
          data-testid="pool-member-to"
          aria-label="To"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {error && (
          <p role="alert" data-testid="pool-error">
            {error}
          </p>
        )}
      </form>
      )}
    </li>
  );
}

/** The sheet's pools and a form to add one. */
function Pools({ user, sheet }: { user: string; sheet: string }) {
  const pools = usePools(sheet);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (n: string) => postJson<Pool[]>(poolsPath(sheet), { user, name: n }),
    onSuccess: (saved) => {
      queryClient.setQueryData(poolsKey(sheet), saved);
      // cuts count against the cap, so the due figures move with them
      void queryClient.invalidateQueries({ queryKey: dueKey(sheet) });
      setName('');
    },
    onError: () => setError('That pool could not be added; the name may already be taken.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('Type a pool name.');
      return;
    }
    if ((pools.data ?? []).some((p) => p.name === n)) {
      setError(`${n} is already a pool.`);
      return;
    }
    if (!once.take()) return;
    add.mutate(n);
  };

  return (
    <section data-testid="pools-panel">
      <h2>Pools</h2>
      <ul>
        {(pools.data ?? []).map((p) => (
          <PoolRow key={p.name} user={user} sheet={sheet} pool={p} all={pools.data ?? []} />
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="pool-form-name"
          placeholder="Pool name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {error && (
          <p role="alert" data-testid="pool-form-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.7, Component: Pools });
