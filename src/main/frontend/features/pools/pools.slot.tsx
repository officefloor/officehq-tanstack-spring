import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { usePeople } from '../people/people';
import { DATE, SHARE, memberKey, poolsKey, usePools } from './pools';
import type { Pool } from './pools';

/** A share the server would take: more than 0.00 and at most 100.00, with up to two decimals. */
function validShare(share: string): boolean {
  if (!SHARE.test(share)) return false;
  const n = Number(share);
  return n > 0 && n <= 100;
}

/** A pool chosen in the member select carries this prefix before its name; a person, their id. */
const POOL_PREFIX = 'pool:';

/** One pool: its total share and balance, its members with their shares, and the control that
 *  adds a person, or another pool (pool:<name>), to it with a share. */
function PoolRow({ sheetId, user, pool, pools }: { sheetId: string; user: string; pool: Pool; pools: Pool[] }) {
  const people = usePeople(sheetId).data ?? [];
  const [chosen, setChosen] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (f: { personId?: number; pool?: string; share: string; from: string; to: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/pools/${encodeURIComponent(pool.name)}/members`, {
        user, personId: f.personId ?? null, pool: f.pool ?? null, share: f.share,
        from: f.from === '' ? null : f.from, to: f.to === '' ? null : f.to }),
    onSuccess: async () => {
      setChosen('');
      setShare('');
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: () => setError('That member could not be added.'),
  });

  const submit = () => {
    setError('');
    if (chosen === '') {
      setError('Choose a person or a pool first.');
      return;
    }
    const s = share.trim();
    const f = from.trim();
    const t = to.trim();
    if ((f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t))) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    if (f !== '' && t !== '' && t < f) {
      setError('The to-date cannot be before the from-date.');
      return;
    }
    if (chosen.startsWith(POOL_PREFIX)) {
      const member = chosen.slice(POOL_PREFIX.length);
      if (member === pool.name) {
        setError('A pool cannot contain itself.');
        return;
      }
      if (pools.some((p) => p.members.some((m) => m.pool === member))) {
        setError('That pool is already a member of a pool.');
        return;
      }
      if (!validShare(s)) {
        setError('Enter a share more than 0.00 and at most 100.00, with up to two decimals.');
        return;
      }
      once(() => add.mutateAsync({ pool: member, share: s, from: f, to: t }));
      return;
    }
    const personId = Number(chosen);
    if (pool.members.some((m) => m.personId === personId)) {
      setError('That person is already in the pool.');
      return;
    }
    if (!validShare(s)) {
      setError('Enter a share more than 0.00 and at most 100.00, with up to two decimals.');
      return;
    }
    once(() => add.mutateAsync({ personId, share: s, from: f, to: t }));
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span> balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li key={memberKey(m)} data-testid={`pool-member-${pool.name}-${memberKey(m)}`}>
            <span data-testid="pool-member-name">{m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>{' '}
            cut <span data-testid="pool-cut">{m.cut ?? ''}</span>
            {(m.periodCuts ?? []).map((pc) => (
              <span key={pc.period}>
                {' '}{pc.period} <span data-testid={`pool-cut-${pc.period}`}>{pc.cut ?? ''}</span>
              </span>
            ))}
            {m.retired ? ' (retired)' : ''}
            {m.from !== null || m.to !== null ? ` (${m.from ?? 'start'} – ${m.to ?? 'open'})` : ''}
          </li>
        ))}
      </ul>
{!pool.crew && (<>
            <select aria-label="Member" data-testid="pool-member-select" value={chosen}
        onChange={(e) => { setChosen(e.target.value); setError(''); }}>
        <option value="">Person or pool…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
        {pools.filter((p) => !p.crew).map((p) => (
          <option key={`pool-${p.name}`} value={POOL_PREFIX + p.name}>
            {POOL_PREFIX + p.name}
          </option>
        ))}
      </select>{' '}
      <input aria-label="Share" placeholder="Share %" inputMode="decimal" data-testid="pool-member-share"
        value={share} onChange={(e) => { setShare(e.target.value); setError(''); }} />{' '}
      from{' '}
      <input type="date" aria-label="Member from" data-testid="pool-member-from"
        value={from} onChange={(e) => { setFrom(e.target.value); setError(''); }} />{' '}
      to{' '}
      <input type="date" aria-label="Member to" data-testid="pool-member-to"
        value={to} onChange={(e) => { setTo(e.target.value); setError(''); }} />{' '}
      <button type="button" data-testid="pool-member-add" disabled={add.isPending} onClick={submit}>
        Add member
      </button>
      </>)}
      {error && (
        <span role="alert" data-testid="pool-error">
          {error}
        </span>
      )}
    </li>
  );
}

/** The sheet's pools and the form that adds one: a name, trimmed, unique on the sheet, not blank. */
function Pools({ sheetId, user }: { sheetId: string; user: string }) {
  const pools = usePools(sheetId).data ?? [];
  const [name, setName] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (n: string) => postJson(`/api/sheets/${encodeURIComponent(sheetId)}/pools`, { user, name: n }),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: () => setError('That pool could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const n = name.trim();
    if (n === '') {
      setError('Enter a name for the pool.');
      return;
    }
    if (pools.some((p) => p.name === n)) {
      setError('A pool of that name already exists.');
      return;
    }
    once(() => add.mutateAsync(n));
  };

  return (
    <section data-testid="pools-panel">
      <h2>Pools</h2>
      <ul>
        {pools.map((p) => (
          <PoolRow key={p.name} sheetId={sheetId} user={user} pool={p} pools={pools} />
        ))}
      </ul>
      <form onSubmit={submit}>
        <input aria-label="Pool name" placeholder="Name" data-testid="pool-form-name"
          value={name} onChange={(e) => { setName(e.target.value); setError(''); }} />{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {error && (
          <span role="alert" data-testid="pool-form-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 10, Component: Pools });
