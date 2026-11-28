import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import { poolsKey, usePools } from './pools';
import type { PoolRow } from './pools';
import { useFig } from '../locale/locale';

// Pools: a named pool (unique, trimmed, not blank) of people, each with a share percent (two
// decimals, more than 0.00, at most 100.00). Each pool shows its total share (a retired member's
// share counts as given; a retired member is left out of the cuts) and whether it is balanced (the total is exactly 100.00). With the sheet's pot set, each
// member of a balanced pool shows their cut of it (worked out by the server); otherwise the cut is empty.
// A member may be another pool, chosen as pool:<name> (the server refuses one already in a pool, a
// cycle, or a chain more than three pools deep); its pot is its cut in the pool above. A membership may
// carry a from-date and a to-date (optional, yyyy-mm-dd; a to-date before the from-date is refused); a
// member whose dates leave out the sheet's today counts in neither the total share nor the cuts.
// Each member also shows their cut as it stood at the end of each period whose to-date is on or before the
// sheet's today (pool-cut-<period>; empty when there was none then).
// A closed or soft-closed period shows the cuts fixed when it was closed, until it is reopened.
// A crew is also listed as a pool (after the pools), its members the crew's: it has no add-member form
// and is not offered as a member of another pool. A pool cannot take a crew's name.

function Pools() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <PoolsPanel key={sheet} />;
}

function PoolsPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const pools = usePools();

  const add = useMutation({
    mutationFn: (n: string) => postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/pools`, { name: n, by: user }),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(name);
  };

  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <form onSubmit={submit} data-testid="pool-form">
        <input
          data-testid="pool-form-name"
          placeholder="Pool name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {add.isError && <span data-testid="pool-form-error">Enter a pool name that is not blank and not already used by a pool or a crew.</span>}
      </form>
      <ul data-testid="pool-rows">
        {(pools.data ?? []).map((p) => (
          <PoolItem key={p.crew ? `crew-${p.id}` : p.id} pool={p} />
        ))}
      </ul>
    </section>
  );
}

function PoolItem({ pool }: { pool: PoolRow }) {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const people = usePeople();
  const pools = usePools();
  // the chosen member: a person's id, or pool:<id> for a pool
  const [member, setMember] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const add = useMutation({
    mutationFn: (v: { member: string; share: string; from: string; to: string }) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/pools/${pool.id}/members`, {
        personId: v.member === '' || v.member.startsWith('pool:') ? null : Number(v.member),
        memberPoolId: v.member.startsWith('pool:') ? Number(v.member.slice(5)) : null,
        share: v.share,
        from: v.from.trim(),
        to: v.to.trim(),
        by: user,
      }),
    onSuccess: async () => {
      setShare('');
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });
  const submitAdd = useSubmitOnce(add);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd({ member, share, from, to });
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share">{fig(pool.totalShare)}</span>%, balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li
            key={m.poolId != null ? `pool-${m.poolId}` : m.personId}
            data-testid={m.poolId != null ? `pool-member-${pool.name}-pool-${m.name}` : `pool-member-${pool.name}-${m.personId}`}
          >
            <span data-testid="pool-member-name">{m.poolId != null ? `pool:${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share">{fig(m.share)}</span>%{m.retired ? ' (retired)' : ''}
            {m.from != null || m.to != null ? (
              <span data-testid="pool-member-dates">
                {' '}
                {m.from ?? '…'} – {m.to ?? '…'}
              </span>
            ) : null}{' '}
            cut{' '}
            <span data-testid="pool-cut">{fig(m.cut ?? '')}</span>
            {m.periodCuts.map((h) => (
              <span key={h.period}>
                {' '}
                {h.period}{' '}
                <span data-testid={`pool-cut-${h.period}`}>{fig(h.cut ?? '')}</span>
              </span>
            ))}
          </li>
        ))}
      </ul>
      {pool.crew ? null : (
      <form onSubmit={submit}>
        <select
          data-testid="pool-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a person or pool</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
          {(pools.data ?? []).filter((p) => !p.crew).map((p) => (
            <option key={`pool-${p.id}`} value={`pool:${p.id}`}>
              {`pool:${p.name}`}
            </option>
          ))}
        </select>
        <input
          data-testid="pool-member-share"
          placeholder="Share %"
          value={share}
          onChange={(e) => {
            setShare(e.target.value);
            add.reset();
          }}
        />
        <input
          data-testid="pool-member-from"
          placeholder="from yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            add.reset();
          }}
        />
        <input
          data-testid="pool-member-to"
          placeholder="to yyyy-mm-dd"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {add.isError && <span data-testid="pool-error">Choose a person not already in the pool, or a pool not already in one, that does not contain this pool and keeps chains at most three pools deep, and a share over 0.00 and at most 100.00, with dates as yyyy-mm-dd and a to-date not before the from-date.</span>}
      </form>
      )}
    </li>
  );
}

export const contribution = HomeMain.fill({ order: 7.85, Component: Pools });
