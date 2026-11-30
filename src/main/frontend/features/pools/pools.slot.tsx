import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/people';
import { DATE } from '../claims/claims';
import { type Pool, useAddPool, useAddPoolMember, usePools, validShare } from './pools';
import { Fig } from '../locale/Fig';

/** One pool: its total share, whether it is balanced, its members and the entry to add one. */
function PoolRow({ sheet, pool, pools }: { sheet: string; pool: Pool; pools: Pool[] }) {
  const people = usePeople(sheet);
  const add = useAddPoolMember(sheet, pool.name);
  /** The chosen member: 'person:<id>' or 'pool:<name>'. */
  const [member, setMember] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    add.reset();
  };
  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong> — total{' '}
      <span data-testid="pool-total-share"><Fig>{pool.totalShare}</Fig></span>%, balanced{' '}
      <span data-testid="pool-balanced"><Fig>{pool.balanced ? 'yes' : 'no'}</Fig></span>
      <ul data-testid="pool-members">
        {pool.members.map((m) => (
          <li
            key={m.memberPool !== null ? `pool:${m.memberPool}` : m.personId}
            data-testid={`pool-member-${pool.name}-${m.memberPool !== null ? `pool-${m.memberPool}` : m.personId}`}
          >
            <span data-testid="pool-member-name">{m.memberPool !== null ? `pool:${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share"><Fig>{m.share}</Fig></span>%{m.retired ? ' (retired: share spread over the others)' : ''}
            {m.from || m.to ? ` (from ${m.from ?? 'the start'} to ${m.to ?? 'open'})` : ''}, cut{' '}
            <span data-testid="pool-cut"><Fig>{m.cut}</Fig></span>
            {Object.entries(m.history ?? {}).map(([period, cut]) => (
              <span key={period}>
                ; at the end of {period}{' '}
                <span data-testid={`pool-cut-${period}`}><Fig>{cut}</Fig></span>
              </span>
            ))}
          </li>
        ))}
      </ul>
      {pool.crew ? (
        <p>A crew: its lead and members share equally.</p>
      ) : (
      <form
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const s = share.trim();
          const f = from.trim();
          const t = to.trim();
          if (member === '' || !validShare(s) || !DATE.test(f) || !DATE.test(t) || (f !== '' && t !== '' && t < f)) {
            setInvalid(true);
            return;
          }
          const chosen = member.startsWith('pool:')
            ? { memberPool: member.slice('pool:'.length) }
            : { personId: Number(member.slice('person:'.length)) };
          add.mutate(
            { ...chosen, share: s, from: f, to: t },
            {
              onSuccess: () => {
                setMember('');
                setShare('');
                setFrom('');
                setTo('');
              },
            },
          );
        }}
      >
        <select
          data-testid="pool-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            changed();
          }}
        >
          <option value="">Choose a person or pool…</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={`person:${p.id}`}>
              {p.name}
            </option>
          ))}
          {pools.filter((p) => !p.crew).map((p) => (
            <option key={`pool:${p.name}`} value={`pool:${p.name}`}>
              {`pool:${p.name}`}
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
        <input
          data-testid="pool-member-from"
          placeholder="From YYYY-MM-DD (optional)"
          size={12}
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            changed();
          }}
        />{' '}
        <input
          data-testid="pool-member-to"
          placeholder="To YYYY-MM-DD (optional)"
          size={12}
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            changed();
          }}
        />{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {(invalid || add.isError) && (
          <p data-testid="pool-error">
            {invalid
              ? 'A member needs a person or pool and a share of more than 0.00 and at most 100.00, with up to two decimals; dates are YYYY-MM-DD, the to-date not before the from-date.'
              : 'Could not add the member: are they already in the pool, or is that pool already in a pool, part of this one, or too deep a chain?'}
          </p>
        )}
      </form>
      )}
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
            {blank ? 'A pool needs a name.' : 'Could not add the pool: is there a pool or crew by that name already?'}
          </p>
        )}
      </form>
      {pools.isError && <p data-testid="pools-error">Could not load the pools.</p>}
      <ul data-testid="pools-list">
        {(pools.data ?? []).map((p) => (
          <PoolRow key={p.name} sheet={sheet} pool={p} pools={pools.data ?? []} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.8, Component: Pools });
