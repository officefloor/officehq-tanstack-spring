import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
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

// One pool's row: its total share and whether it is balanced, its members each with their share,
// and a person select with a share that adds a member. A refusal shows on the pool.
function PoolRow({ pool, people, sheetId, user }: { pool: Pool; people: Person[]; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [personId, setPersonId] = useState('');
  const [share, setShare] = useState('');
  const [error, setError] = useState('');

  const add = useSingleMutation({
    mutationFn: (v: { personId: number; share: string }) => addPoolMember(sheetId, pool.id, v.personId, v.share, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setShare('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That person is already in the pool.'
          : e instanceof HttpError && (e.status === 400 || e.status === 422)
            ? 'The share must be more than 0.00 and at most 100.00, with two decimals.'
            : 'The member could not be added.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const id = Number(personId);
    if (personId === '' || !people.some((p) => p.id === id)) {
      setError('Choose a person to add.');
      return;
    }
    if (pool.members.some((m) => m.personId === id)) {
      setError('That person is already in the pool.');
      return;
    }
    const problem = shareProblem(share);
    if (problem) {
      setError(problem);
      return;
    }
    add.mutate({ personId: id, share: share.trim() });
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span>, balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li key={m.personId} data-testid={`pool-member-${pool.name}-${m.personId}`}>
            <span data-testid="pool-member-name">{m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>%{m.retired ? ' (retired)' : ''}, cut{' '}
            <span data-testid="pool-cut">{m.cut ?? ''}</span>
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <select
          data-testid="pool-member-select"
          aria-label="Person"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            setError('');
          }}
        >
          <option value="">Choose a person</option>
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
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
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {error && (
          <span data-testid="pool-error" role="alert">
            {error}
          </span>
        )}
      </form>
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
          ? 'A pool already has that name.'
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
    if ((pools.data ?? []).some((p) => p.name === n)) {
      setError('A pool already has that name.');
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
          <PoolRow key={p.id} pool={p} people={people.data ?? []} sheetId={sheetId} user={user} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.8, Component: Pools });
