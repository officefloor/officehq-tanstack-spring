import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/people';
import { type Pool, useAddPool, useAddPoolMember, usePools, validShare } from './pools';

/** One pool: its total share, whether it is balanced, its members and the entry to add one. */
function PoolRow({ sheet, pool }: { sheet: string; pool: Pool }) {
  const people = usePeople(sheet);
  const add = useAddPoolMember(sheet, pool.name);
  const [personId, setPersonId] = useState('');
  const [share, setShare] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share">{pool.totalShare}</span>%, balanced{' '}
      <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul data-testid="pool-members">
        {pool.members.map((m) => (
          <li key={m.personId} data-testid={`pool-member-${pool.name}-${m.personId}`}>
            <span data-testid="pool-member-name">{m.name}</span>{' '}
            <span data-testid="pool-share">{m.share}</span>%{m.retired ? ' (retired: counts 0.00)' : ''}, cut{' '}
            <span data-testid="pool-cut">{m.cut}</span>
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const s = share.trim();
          if (personId === '' || !validShare(s)) {
            setInvalid(true);
            return;
          }
          add.mutate(
            { personId: Number(personId), share: s },
            {
              onSuccess: () => {
                setPersonId('');
                setShare('');
              },
            },
          );
        }}
      >
        <select
          data-testid="pool-member-select"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            changed();
          }}
        >
          <option value="">Choose a person…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
        </select>{' '}
        <input
          data-testid="pool-member-share"
          placeholder="Share %"
          size={7}
          value={share}
          onChange={(e) => {
            setShare(e.target.value);
            changed();
          }}
        />{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {(invalid || add.isError) && (
          <p data-testid="pool-error">
            {invalid
              ? 'A member needs a person and a share of more than 0.00 and at most 100.00, with up to two decimals.'
              : 'Could not add the member: are they already in the pool?'}
          </p>
        )}
      </form>
    </li>
  );
}

/** The sheet's pools and the form to add one. */
function Pools({ sheet }: { sheet: string }) {
  const pools = usePools(sheet);
  const add = useAddPool(sheet);
  const [name, setName] = useState('');
  const [blank, setBlank] = useState(false);
  const changed = () => {
    setBlank(false);
    add.reset();
  };
  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <form
        data-testid="pool-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const value = name.trim();
          if (value === '') {
            setBlank(true);
            return;
          }
          add.mutate(value, { onSuccess: () => setName('') });
        }}
      >
        <input
          data-testid="pool-form-name"
          placeholder="Pool name"
          size={16}
          maxLength={200}
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            changed();
          }}
        />{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {(blank || add.isError) && (
          <p data-testid="pool-form-error">
            {blank ? 'A pool needs a name.' : 'Could not add the pool: is there one by that name already?'}
          </p>
        )}
      </form>
      {pools.isError && <p data-testid="pools-error">Could not load the pools.</p>}
      <ul data-testid="pools-list">
        {(pools.data ?? []).map((p) => (
          <PoolRow key={p.name} sheet={sheet} pool={p} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.8, Component: Pools });
