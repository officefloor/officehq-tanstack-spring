import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { usePeople } from '../people/people';
import { memberKey, poolsKey, usePools, type Pool } from './pools';
import { useFigures } from '../locale/locale';

const SHARE = /^\d{1,3}(\.\d{1,2})?$/;
const DATE = /^\d{4}-\d{2}-\d{2}$/;

// One pool's row: its members with their shares, its total share and whether it is balanced, and the entry that adds
// a member (a person on the sheet, or another pool as pool:<name>, not already in the pool, with a share more than 0.00
// and at most 100.00). The server refuses a pool already in a pool, one that would contain itself, or a chain of pools
// more than three deep. A membership may carry a from-date and a to-date (each optional; a to-date before the
// from-date is refused); a member whose dates do not include the sheet's today is left out of the pool's figures.
const POOL_PREFIX = 'pool:';

function PoolRow({ sheet, pool, all }: { sheet: string; pool: Pool; all: Pool[] }) {
  const fig = useFigures();
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const [personId, setPersonId] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const submitOnce = useSubmitOnce();

  const add = useMutation({
    mutationFn: ({ id, s, f, t }: { id: string; s: string; f: string; t: string }) => {
      const n = Number(s);
      const sub = id.startsWith(POOL_PREFIX) ? id.slice(POOL_PREFIX.length) : null;
      const already = pool.members.some((m) => (sub != null ? m.pool === sub : m.pool == null && String(m.personId) === id));
      const badDates = (f !== '' && !DATE.test(f)) || (t !== '' && !DATE.test(t)) || (f !== '' && t !== '' && t < f);
      if (id === '' || !SHARE.test(s) || !(n > 0) || n > 100 || already || sub === pool.name || badDates) {
        return Promise.reject(new Error('pool member'));
      }
      return postJson(
        `/api/sheets/${encodeURIComponent(sheet)}/pools/members`,
        sub != null
          ? { pool: pool.name, memberPool: sub, share: s, from: f, to: t }
          : { pool: pool.name, personId: Number(id), share: s, from: f, to: t },
      );
    },
    onSuccess: async () => {
      setPersonId('');
      setShare('');
      setFrom('');
      setTo('');
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong>{' '}
      Total share: <span data-testid="pool-total-share">{fig(pool.totalShare)}</span>{' '}
      Balanced: <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li key={memberKey(m)} data-testid={`pool-member-${pool.name}-${memberKey(m)}`}>
            <span data-testid="pool-member-name">{m.pool != null ? `${POOL_PREFIX}${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share">{fig(m.share)}</span>{' '}
            cut: <span data-testid="pool-cut">{fig(m.cut)}</span>
            {(m.history ?? []).map((h) => (
              <span key={h.period}>
                {' '}{h.period}: <span data-testid={`pool-cut-${h.period}`}>{fig(h.cut)}</span>
              </span>
            ))}
            {(m.from != null || m.to != null) && ` (${m.from ?? '…'} – ${m.to ?? '…'})`}
            {m.retired && ' (retired: no cut)'}
          </li>
        ))}
      </ul>
      {!pool.crew && <form
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync({ id: personId, s: share.trim(), f: from.trim(), t: to.trim() });
          });
        }}
      >
        <select
          data-testid="pool-member-select"
          value={personId}
          onChange={(e) => {
            setPersonId(e.target.value);
            add.reset();
          }}
        >
          <option value="">Choose a person or pool</option>
          {(people.data ?? []).map((p) => (
            <option key={p.id} value={String(p.id)}>
              {p.name}
            </option>
          ))}
          {all.filter((p) => !p.crew).map((p) => (
            <option key={`pool-${p.id}`} value={`${POOL_PREFIX}${p.name}`}>
              {`${POOL_PREFIX}${p.name}`}
            </option>
          ))}
        </select>{' '}
        <input
          data-testid="pool-member-share"
          placeholder="Share %"
          value={share}
          onChange={(e) => {
            setShare(e.target.value);
            add.reset();
          }}
        />{' '}
        <input
          data-testid="pool-member-from"
          placeholder="from YYYY-MM-DD"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            add.reset();
          }}
        />{' '}
        <input
          data-testid="pool-member-to"
          placeholder="to YYYY-MM-DD"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            add.reset();
          }}
        />{' '}
        <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
          Add member
        </button>
        {add.isError && (
          <span data-testid="pool-error" role="alert">
            {' '}Choose a person or pool not already in the pool, with a share more than 0.00 and at most 100.00, and a to-date not before the from-date. A pool
            can be in only one pool, cannot contain itself, and a chain of pools is at most three deep.
          </span>
        )}
      </form>}
    </li>
  );
}

// The sheet's pools, in the order they were added, and the form that adds one (a name, trimmed; a blank one or one
// the sheet already has is refused).
function Pools({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const pools = usePools(sheet);
  const [name, setName] = useState('');
  const submitOnce = useSubmitOnce();

  const add = useMutation({
    mutationFn: (n: string) => {
      if (n === '' || (pools.data ?? []).some((p) => p.name === n)) return Promise.reject(new Error('pool'));
      return postJson(`/api/sheets/${encodeURIComponent(sheet)}/pools`, { name: n });
    },
    onSuccess: async () => {
      setName('');
      await qc.invalidateQueries({ queryKey: poolsKey(sheet) });
    },
  });

  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <ul data-testid="pool-list">
        {(pools.data ?? []).map((p) => (
          <PoolRow key={p.id} sheet={sheet} pool={p} all={pools.data ?? []} />
        ))}
      </ul>
      <form
        data-testid="pool-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(name.trim());
          });
        }}
      >
        <input
          data-testid="pool-form-name"
          placeholder="Pool name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            add.reset();
          }}
        />{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={add.isPending}>
          Add pool
        </button>
        {add.isError && (
          <span data-testid="pool-form-error" role="alert">
            {' '}Enter a pool name that is not blank and not already on the sheet as a pool or a crew.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 21.5, Component: Pools });
