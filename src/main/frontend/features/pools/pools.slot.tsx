import { Fig } from '../locale/locale';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { usePeople, type Person } from '../people/people';
import { downloadCsv } from '../../api/csv';
import { addPool, addPoolMember, fetchPools, poolsKey, usePools, type Pool } from './pools';

// One pool's row: its total share and whether it is balanced, its members with their shares, and
// a member select (a person, or another pool as pool:<name>) with a share to add a member. A refused
// add shows the error on the pool.
function PoolRow({ sheetId, pool, people, pools }: { sheetId: string; pool: Pool; people: Person[]; pools: Pool[] }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const submitOnce = useSubmitOnce();
  // The chosen member: "person:<id>" or "pool:<id>".
  const [member, setMember] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');

  const add = useMutation({
    mutationFn: (v: { member: string; share: string; from: string; to: string }) => {
      const [kind, id] = v.member.split(':');
      return addPoolMember(sheetId, pool.id, kind === 'pool' ? { memberPoolId: Number(id) } : { personId: Number(id) },
        v.share, user, { from: v.from, to: v.to });
    },
    onSuccess: async () => {
      setShare('');
      setFrom('');
      setTo('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <li data-testid={`pool-row-${pool.name}`}>
      <strong data-testid="pool-name">{pool.name}</strong>{' '}
      total <span data-testid="pool-total-share"><Fig v={pool.totalShare} /></span>{' '}
      balanced <span data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</span>
      <ul>
        {pool.members.map((m) => (
          <li key={m.id} data-testid={m.memberPoolId != null ? `pool-member-${pool.name}-pool-${m.name}` : `pool-member-${pool.name}-${m.personId}`}>
            <span data-testid="pool-member-name">{m.memberPoolId != null ? `pool:${m.name}` : m.name}</span>{' '}
            <span data-testid="pool-share"><Fig v={m.share} /></span>{' '}
            cut <span data-testid="pool-cut"><Fig v={m.cut ?? ''} /></span>
            {pool.periods.map((name) => (
              <span key={name}>
                {' '}{name} <span data-testid={`pool-cut-${name}`}><Fig v={m.cuts[name] ?? ''} /></span>
              </span>
            ))}
            {m.retired && ' (retired)'}
            {(m.from != null || m.to != null) && ` (${m.from ?? '…'} to ${m.to ?? '…'})`}
            {!m.active && ' (not in force today)'}
          </li>
        ))}
      </ul>
      {pool.crew ? (
        <em> (a crew: its lead and members, at equal shares)</em>
      ) : (
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync({ member, share, from, to });
          });
        }}
      >
        <select
          data-testid="pool-member-select"
          value={member}
          onChange={(e) => {
            setMember(e.target.value);
            add.reset();
          }}
        >
          <option value="">(member)</option>
          {people.map((p) => (
            <option key={`person-${p.id}`} value={`person:${p.id}`}>
              {p.name}
            </option>
          ))}
          {pools.filter((p) => !p.crew).map((p) => (
            <option key={`pool-${p.id}`} value={`pool:${p.id}`}>
              {`pool:${p.name}`}
            </option>
          ))}
        </select>{' '}
        <label>
          Share{' '}
          <input
            data-testid="pool-member-share"
            type="text"
            inputMode="decimal"
            value={share}
            onChange={(e) => {
              setShare(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <input
          data-testid="pool-member-from"
          placeholder="from yyyy-mm-dd (blank: no start)"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            add.reset();
          }}
        />{' '}
        <input
          data-testid="pool-member-to"
          placeholder="to yyyy-mm-dd (blank: no end)"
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
            Choose a person not already in the pool, or a pool not already in a pool that would not contain
            itself or make a chain more than three pools deep, with a share above 0.00 and at most 100.00 (two
            decimals), and a to-date not before the from-date (yyyy-mm-dd).
          </span>
        )}
      </form>
      )}
    </li>
  );
}

// The sheet's pools: a name entry to add one, and each pool's row.
function Pools({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const pools = usePools(sheetId).data ?? [];
  const people = usePeople(sheetId).data ?? [];
  const [name, setName] = useState('');
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (n: string) => addPool(sheetId, n, user),
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  // Downloads every pool's members, pools and members in the order added, re-read from the store,
  // a pool member as pool:<name> and the cut as its row shows it (empty when none).
  const exportPools = async () => {
    const latest = await queryClient.fetchQuery({
      queryKey: poolsKey(sheetId),
      queryFn: () => fetchPools(sheetId, user),
      staleTime: 0,
    });
    const lines = [['pool', 'member', 'share', 'cut']];
    for (const pool of latest) {
      for (const m of pool.members) {
        lines.push([pool.name, m.memberPoolId != null ? `pool:${m.name}` : m.name, m.share, m.cut ?? '']);
      }
    }
    downloadCsv(lines, 'pools.csv');
  };

  return (
    <section data-testid="pools">
      <h2>Pools</h2>
      <button type="button" data-testid="export-pools" onClick={() => void exportPools()}>
        Export pools
      </button>
      <form
        data-testid="pool-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(name);
          });
        }}
      >
        <label>
          Name{' '}
          <input
            data-testid="pool-form-name"
            type="text"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={save.isPending}>
          Add pool
        </button>
        {save.isError && (
          <span data-testid="pool-form-error" role="alert">
            A pool name must not be blank or already taken by a pool or a crew.
          </span>
        )}
      </form>
      <ul data-testid="pool-list">
        {pools.map((p) => (
          <PoolRow key={p.id} sheetId={sheetId} pool={p} people={people} pools={pools} />
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9.7, Component: Pools });
