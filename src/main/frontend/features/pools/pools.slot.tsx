import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { useCrews } from '../crews/crewsQuery';
import { usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { addPool, addPoolMember, poolsKey, usePools } from './poolsQuery';
import type { Pool } from './poolsQuery';

const SHARE = /^\d{1,3}(\.\d{1,2})?$/;

/** Why a share is refused, or '' when it is fine: two decimals at most, more than 0.00, at most 100.00. */
function shareProblem(share: string): string {
  const s = share.trim();
  if (!SHARE.test(s)) return 'A share is a percent with at most two decimals.';
  const n = Number(s);
  if (!(n > 0) || n > 100) return 'A share is more than 0.00 and at most 100.00.';
  return '';
}

/** Why a membership's dates are refused, or '' when they are fine: a to-date is never before the from-date. */
function datesProblem(from: string, to: string): string {
  return from !== '' && to !== '' && to < from ? 'The to-date cannot be before the from-date.' : '';
}

const MAX_DEPTH = 3;

/** Why adding pool `memberId` to pool `poolId` is refused, or '' when it is fine: a pool is a member
 *  of at most one pool, never contains itself through any chain, and a chain is at most three deep. */
function nestProblem(pools: Pool[], poolId: number, memberId: number): string {
  const parentOf = new Map<number, number>();
  const childrenOf = new Map<number, number[]>();
  for (const p of pools) {
    for (const m of p.members) {
      if (m.poolId != null) {
        parentOf.set(m.poolId, p.id);
        childrenOf.set(p.id, [...(childrenOf.get(p.id) ?? []), m.poolId]);
      }
    }
  }
  if (poolId === memberId) return 'A pool cannot contain itself.';
  if (parentOf.has(memberId)) return 'That pool is already a member of a pool.';
  let above = 0;
  const seen = new Set<number>();
  for (let at: number | undefined = poolId; at !== undefined && !seen.has(at); at = parentOf.get(at)) {
    seen.add(at);
    if (at === memberId) return 'A pool cannot contain itself.';
    above++;
  }
  const height = (id: number, visited: Set<number>): number => {
    if (visited.has(id)) return 0;
    visited.add(id);
    return 1 + Math.max(0, ...(childrenOf.get(id) ?? []).map((c) => height(c, visited)));
  };
  if (above + height(memberId, new Set()) > MAX_DEPTH) return 'A chain of pools is at most three deep.';
  return '';
}

// One pool's row: its total share and whether it is balanced, its members each with their share,
// and a member select (a person, or another pool as pool:<name>) with a share that adds a member.
// A refusal shows on the pool. A crew's row has no member form: its members follow the crew.
function PoolRow({
  pool,
  pools,
  people,
  sheetId,
  user,
}: {
  pool: Pool;
  pools: Pool[];
  people: Person[];
  sheetId: string;
  user: string;
}) {
  const queryClient = useQueryClient();
  // 'person:<id>' or 'pool:<id>'
  const [member, setMember] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');

  const add = useSingleMutation({
    mutationFn: (v: { member: { personId: number } | { poolId: number }; share: string }) =>
      addPoolMember(sheetId, pool.id, v.member, v.share, { from, to }, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setShare('');
      setFrom('');
      setTo('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That member cannot be added to the pool.'
          : e instanceof HttpError && (e.status === 400 || e.status === 422)
            ? 'The share must be more than 0.00 and at most 100.00, with two decimals, and the to-date not before the from-date.'
            : 'The member could not be added.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const [kind, raw] = member.split(':');
    const id = Number(raw);
    const problem = shareProblem(share) || datesProblem(from, to);
    if (kind === 'pool' && pools.some((p) => p.id === id)) {
      const nest = nestProblem(pools, pool.id, id);
      if (nest) {
        setError(nest);
        return;
      }
      if (problem) {
        setError(problem);
        return;
      }
      add.mutate({ member: { poolId: id }, share: share.trim() });
      return;
    }
    if (kind !== 'person' || !people.some((p) => p.id === id)) {
      setError('Choose a member to add.');
      return;
    }
    if (pool.members.some((m) => m.personId === id)) {
      setError('That person is already in the pool.');
      return;
    }
    if (problem) {
      setError(problem);
      return;
    }
    add.mutate({ member: { personId: id }, share: share.trim() });
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span>, balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li
            key={m.poolId != null ? `pool-${m.poolId}` : `person-${m.personId}`}
            data-testid={m.poolId != null ? `pool-member-${pool.name}-pool-${m.name}` : `pool-member-${pool.name}-${m.personId}`}
          >
            <span data-testid="pool-member-name">{m.poolId != null ? `pool:${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>%{m.retired ? ' (retired)' : ''}
            {m.from || m.to ? ` (${m.from ?? '…'} to ${m.to ?? '…'})` : ''}
            {m.current ? '' : ' (not current)'}, cut{' '}
            <span data-testid="pool-cut">{m.cut ?? ''}</span>
            {(m.history ?? []).map((h) => (
              <span key={h.period}>
                {'; '}
                {h.period}{' '}
                <span data-testid={`pool-cut-${h.period}`}>{h.cut ?? ''}</span>
              </span>
            ))}
          </li>
        ))}
      </ul>
      {pool.crew ? (
        <em>A crew: its lead and members share equally.</em>
      ) : (
      <form onSubmit={submit}>
        <select
          data-testid="pool-member-select"
          aria-label="Member"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a member</option>
          {people.map((p) => (
            <option key={`person-${p.id}`} value={`person:${p.id}`}>
              {p.name}
            </option>
          ))}
          {pools.map((p) => (
            <option key={`pool-${p.id}`} value={`pool:${p.id}`}>
              {`pool:${p.name}`}
            </option>
          ))}
        </select>{' '}
        <input
          data-testid="pool-member-share"
          aria-label="Share percent"
          placeholder="0.00"
          value={share}
          onChange={(e) => {
            setShare(e.target.value);
            setError('');
          }}
        />{' '}
        <label>
          From{' '}
          <input
            data-testid="pool-member-from"
            type="date"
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
            data-testid="pool-member-to"
            type="date"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {error && (
          <span data-testid="pool-error" role="alert">
            {error}
          </span>
        )}
      </form>
      )}
    </li>
  );
}

// The sheet's pools: a form that adds one (name trimmed; blank or taken is refused), and a row for
// each pool with its members.
function Pools() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const pools = usePools(sheetId, user, sheet.isSuccess);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const crews = useCrews(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (n: string) => addPool(sheetId, n, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setName('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'A pool or a crew already has that name.'
          : e instanceof HttpError && (e.status === 400 || e.status === 422)
            ? 'A pool needs a name.'
            : 'The pool could not be added.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('A pool needs a name.');
      return;
    }
    if ((pools.data ?? []).some((p) => p.name === n) || (crews.data ?? []).some((c) => c.name === n)) {
      setError('A pool or a crew already has that name.');
      return;
    }
    save.mutate(n);
  };

  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <form onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="pool-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={save.isPending}>
          Add pool
        </button>
        {error && (
          <span data-testid="pool-form-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {pools.isError && <p role="alert">The pools could not be loaded.</p>}
      <ul>
        {(pools.data ?? []).map((p) => (
          <PoolRow
            key={p.crew ? `crew-${p.id}` : `pool-${p.id}`}
            pool={p}
            pools={(pools.data ?? []).filter((q) => !q.crew)} people={people.data ?? []} sheetId={sheetId} user={user} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.8, Component: Pools });
