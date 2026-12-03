import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { usePeople } from '../people/usePeople';
import { useAddPool, useAddPoolMember, usePools, type Pool } from './usePools';

/** One pool: its total share, whether it is balanced, its members and the entry adding one. */
function PoolRow({ sheetId, pool }: { sheetId: string; pool: Pool }) {
  const people = usePeople(sheetId).data ?? [];
  const pools = usePools(sheetId).data ?? [];
  const add = useAddPoolMember(sheetId, pool.id);
  const submitOnce = useSubmitOnce(add);
  // the chosen member: a person's id, or pool:<id>
  const [member, setMember] = useState('');
  const [share, setShare] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(
      {
        personId: member === '' || member.startsWith('pool:') ? null : Number(member),
        poolId: member.startsWith('pool:') ? Number(member.slice('pool:'.length)) : null,
        share,
      },
      { onSuccess: () => setShare('') },
    );
  };

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span>, balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li
            key={m.poolId !== null ? `pool-${m.poolId}` : m.personId}
            data-testid={`pool-member-${pool.name}-${m.poolId !== null ? `pool-${m.name}` : m.personId}`}
          >
            <span data-testid="pool-member-name">{m.poolId !== null ? `pool:${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>
            {m.retired && ' (retired)'} cut <span data-testid="pool-cut">{m.cut ?? ''}</span>
          </li>
        ))}
      </ul>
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
          {people.map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
          {pools.map((p) => (
            <option key={`pool-${p.id}`} value={`pool:${p.id}`}>
              {`pool:${p.name}`}
            </option>
          ))}
        </select>{' '}
        <label>
          Share %{' '}
          <input
            data-testid="pool-member-share"
            value={share}
            onChange={(e) => {
              setShare(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {add.isError && (
          <p role="alert" data-testid="pool-error">
            Choose a person not already in the pool, or a pool that is in no other pool, does not
            contain this one and keeps the chain at most three deep, with a share of two decimals,
            more than 0.00 and at most 100.00.
          </p>
        )}
      </form>
    </li>
  );
}

/** The sheet's pools and the form that adds one. */
function Pools({ sheetId }: { sheetId: string }) {
  const pools = usePools(sheetId).data ?? [];
  const add = useAddPool(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [name, setName] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitOnce(name, { onSuccess: () => setName('') });
  };

  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <form data-testid="pool-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="pool-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {add.isError && (
          <p role="alert" data-testid="pool-form-error">
            Enter a pool name that is not blank and not already used.
          </p>
        )}
      </form>
      <ul data-testid="pool-list">
        {pools.map((p) => (
          <PoolRow key={p.id} sheetId={sheetId} pool={p} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.8, Component: Pools });
