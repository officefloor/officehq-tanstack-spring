import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { usePeople } from '../people/people';
import { SHARE, poolsKey, usePools } from './pools';
import type { Pool } from './pools';

/** A share the server would take: more than 0.00 and at most 100.00, with up to two decimals. */
function validShare(share: string): boolean {
  if (!SHARE.test(share)) return false;
  const n = Number(share);
  return n > 0 && n <= 100;
}

/** One pool: its total share and balance, its members with their shares, and the control that
 *  adds a person to it with a share. */
function PoolRow({ sheetId, user, pool }: { sheetId: string; user: string; pool: Pool }) {
  const people = usePeople(sheetId).data ?? [];
  const [chosen, setChosen] = useState('');
  const [share, setShare] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (f: { personId: number; share: string }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/pools/${encodeURIComponent(pool.name)}/members`, {
        user, personId: f.personId, share: f.share }),
    onSuccess: async () => {
      setChosen('');
      setShare('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
    onError: () => setError('That member could not be added.'),
  });

  const submit = () => {
    setError('');
    if (chosen === '') {
      setError('Choose a person first.');
      return;
    }
    const personId = Number(chosen);
    if (pool.members.some((m) => m.personId === personId)) {
      setError('That person is already in the pool.');
      return;
    }
    const s = share.trim();
    if (!validShare(s)) {
      setError('Enter a share more than 0.00 and at most 100.00, with up to two decimals.');
      return;
    }
    once(() => add.mutateAsync({ personId, share: s }));
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span> balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li key={m.personId} data-testid={`pool-member-${pool.name}-${m.personId}`}>
            <span data-testid="pool-member-name">{m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>{' '}
            cut <span data-testid="pool-cut">{m.cut ?? ''}</span>
            {m.retired ? ' (retired)' : ''}
          </li>
        ))}
      </ul>
      <select aria-label="Member" data-testid="pool-member-select" value={chosen}
        onChange={(e) => { setChosen(e.target.value); setError(''); }}>
        <option value="">Person…</option>
        {people.map((p) => (
          <option key={p.id} value={String(p.id)}>
            {p.name}
          </option>
        ))}
      </select>{' '}
      <input aria-label="Share" placeholder="Share %" inputMode="decimal" data-testid="pool-member-share"
        value={share} onChange={(e) => { setShare(e.target.value); setError(''); }} />{' '}
      <button type="button" data-testid="pool-member-add" disabled={add.isPending} onClick={submit}>
        Add member
      </button>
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
          <PoolRow key={p.name} sheetId={sheetId} user={user} pool={p} />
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
