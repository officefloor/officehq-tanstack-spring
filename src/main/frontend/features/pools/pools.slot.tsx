import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople, type PersonView } from '../people/usePeople';
import { usePeriods, type PeriodView } from '../periods/usePeriods';
import { useSheetToday } from '../sheet/useSheet';
import { periodCut, poolsKey, usePoolHistory, usePools, type PoolView } from './usePools';

// A share percent: at most two decimals, more than 0.00 and at most 100.00.
const SHARE = /^\d{1,3}(\.\d{1,2})?$/;
const validShare = (s: string) => SHARE.test(s) && Number(s) > 0 && Number(s) <= 100;

// The chosen member: a person's id, or 'pool:<name>' for another pool.
// The membership may run over dates (inclusive; blank: open-ended); a to-date before the from-date is refused.
type MemberFields = { member: string; share: string; from: string; to: string };
const EMPTY_MEMBER: MemberFields = { member: '', share: '', from: '', to: '' };
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const POOL_PREFIX = 'pool:';

// One pool's row: its members (each with their share and cut of the sheet's pot), total share and balanced yes/no, and an entry
// that adds a member: a person, or another pool (chosen as pool:<name>). A person already in the pool, a pool
// that is already a member of one, would contain itself or make a chain more than three deep, or a bad share,
// is refused, shown on the pool.
function PoolRow({
  sheetId,
  user,
  pool,
  people,
  pools,
  periods,
  history,
}: {
  sheetId: string;
  user: string;
  pool: PoolView;
  people: PersonView[];
  pools: PoolView[];
  periods: PeriodView[];
  history: Map<string, PoolView[]>;
}) {
  const [fields, setFields] = useState<MemberFields>(EMPTY_MEMBER);
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (f: MemberFields) => {
      const share = f.share.trim();
      if (f.member === '') return Promise.reject(new Error('no member'));
      if (!validShare(share)) return Promise.reject(new Error('invalid share'));
      const from = f.from.trim() === '' ? null : f.from.trim();
      const to = f.to.trim() === '' ? null : f.to.trim();
      if ((from !== null && !DATE.test(from)) || (to !== null && !DATE.test(to))) {
        return Promise.reject(new Error('invalid date'));
      }
      if (from !== null && to !== null && to < from) return Promise.reject(new Error('to before from'));
      const url = `/api/sheets/${encodeURIComponent(sheetId)}/pools/${encodeURIComponent(pool.name)}/members`;
      if (f.member.startsWith(POOL_PREFIX)) {
        return postJson<PoolView>(url, { memberPool: f.member.slice(POOL_PREFIX.length), share, from, to, user });
      }
      if (pool.members.some((m) => String(m.personId) === f.member)) return Promise.reject(new Error('already in pool'));
      return postJson<PoolView>(url, { personId: Number(f.member), share, from, to, user });
    },
    onSuccess: async () => {
      setFields(EMPTY_MEMBER);
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  const change = (f: Partial<MemberFields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    add.reset();
  };

  return (
    <tr data-testid={`pool-row-${pool.name}`}>
      <td data-testid="pool-name">{pool.name}</td>
      <td>
        <ul>
          {pool.members.map((m) => (
            <li
              key={m.id}
              data-testid={`pool-member-${pool.name}-${m.memberPool !== null ? `pool-${m.memberPool}` : m.personId}`}
            >
              <span data-testid="pool-member-name">
                {m.memberPool !== null ? `${POOL_PREFIX}${m.name}` : m.name}
              </span>
              {m.retired ? ' (retired)' : ''}: <span data-testid="pool-share">{m.share}</span>%{' '}
              cut <span data-testid="pool-cut">{m.cut ?? ''}</span>
              {m.from !== null || m.to !== null ? ` (${m.from ?? '…'} to ${m.to ?? '…'})` : ''}
              {periods.map((p) => (
                <span key={p.name}>
                  {' '}{p.name}:{' '}
                  <span data-testid={`pool-cut-${p.name}`}>{periodCut(p, history.get(p.name), pool, m)}</span>
                </span>
              ))}
            </li>
          ))}
        </ul>
        <form
          onSubmit={(e) => {
            e.preventDefault();
            add.reset();
            add.mutate(fields);
          }}
        >
          <select
            data-testid="pool-member-select"
            aria-label={`Member to add to ${pool.name}`}
            value={fields.member}
            onChange={(e) => change({ member: e.target.value })}
          >
            <option value="">Choose a person or pool</option>
            {people.map((p) => (
              <option key={p.id} value={String(p.id)}>
                {p.name}
              </option>
            ))}
            {pools.map((p) => (
              <option key={`pool-${p.id}`} value={`${POOL_PREFIX}${p.name}`}>
                {`${POOL_PREFIX}${p.name}`}
              </option>
            ))}
          </select>{' '}
          <input
            data-testid="pool-member-share"
            aria-label={`Share in ${pool.name}`}
            placeholder="Share %"
            inputMode="decimal"
            value={fields.share}
            onChange={(e) => change({ share: e.target.value })}
          />{' '}
          <input
            data-testid="pool-member-from"
            type="date"
            aria-label={`Member from-date in ${pool.name}`}
            value={fields.from}
            onChange={(e) => change({ from: e.target.value })}
          />{' '}
          <input
            data-testid="pool-member-to"
            type="date"
            aria-label={`Member to-date in ${pool.name}`}
            value={fields.to}
            onChange={(e) => change({ to: e.target.value })}
          />{' '}
          <button type="submit" data-testid="pool-member-add" disabled={add.isPending}>
            Add member
          </button>
          {add.isError && (
            <span role="alert" data-testid="pool-error">
              {' '}A member is a person not already in the pool, or a pool that is not a member of one, does not
              contain this pool and keeps a chain of pools at most three deep; with a share above 0.00 and at most
              100.00 (two decimals), and a to-date not before its from-date.
            </span>
          )}
        </form>
      </td>
      <td data-testid="pool-total-share">{pool.totalShare}</td>
      <td data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</td>
    </tr>
  );
}

// The sheet's pools and a form that adds one. A blank name, or one the sheet already has (after trimming),
// is refused, shown beside the form. A person can be in several pools; a pool in at most one.
function Pools({ sheetId, user }: { sheetId: string; user: string }) {
  const pools = usePools(sheetId);
  const people = usePeople(sheetId);
  const periods = usePeriods(sheetId);
  const today = useSheetToday(sheetId);
  // Each member's cut as it stood at the end of each period ended by the sheet's today (empty otherwise);
  // a closed or soft-closed period shows the cuts fixed when it was closed instead.
  const history = usePoolHistory(sheetId, periods.data ?? [], today);
  const [name, setName] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (n: string) => {
      const text = n.trim();
      if (text === '') return Promise.reject(new Error('blank name'));
      return postJson<PoolView>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`, { name: text, user });
    },
    onSuccess: async () => {
      setName('');
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <section data-testid="pools-panel">
      <h2>Pools</h2>
      <table>
        <thead>
          <tr>
            <th>Name</th>
            <th>Members</th>
            <th>Total share</th>
            <th>Balanced</th>
          </tr>
        </thead>
        <tbody>
          {(pools.data ?? []).map((p) => (
            <PoolRow
              key={p.id}
              sheetId={sheetId}
              user={user}
              pool={p}
              people={people.data ?? []}
              pools={pools.data ?? []}
              periods={periods.data ?? []}
              history={history}
            />
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          add.mutate(name);
        }}
      >
        <input
          data-testid="pool-form-name"
          aria-label="Pool name"
          placeholder="Name"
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
          <span role="alert" data-testid="pool-form-error">
            {' '}A pool needs a name the sheet does not already have.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.8, Component: Pools });
