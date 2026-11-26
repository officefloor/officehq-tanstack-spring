import { useFigure } from '../locale/useLocale';
import { Fragment, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePeople } from '../people/usePeople';
import { usePeriods } from '../periods/usePeriods';
import type { Period } from '../periods/usePeriods';
import { useSheetToday } from '../sheet/useSheet';
import type { Pool } from './usePools';
import { cutThen, memberKey, poolsKey, usePools, usePoolsAt } from './usePools';
import { ExportPools } from './ExportPools';

/**
 * One pool's row: its total share and whether it is balanced, its members (each with their share and
 * their cut of the pot: empty while the pool is unbalanced or the sheet has no pot),
 * and the entry that adds a member: a person, or another pool (chosen as pool:<name>). A person already
 * in the pool, a pool already a member of a pool, one that would contain itself through a chain or make
 * a chain of pools more than three deep, a share that is not above 0.00 and
 * at most 100.00 with two decimals, a to-date before the from-date (both optional: the membership's
 * dates; a member out of them on the sheet's today is left out of the pool entirely),
 * or a user who may not edit is refused with the pool's error,
 * which goes as soon as the entry is changed or submitted again. A crew's pool has no entry: its
 * members are the crew's. Each member also shows, for every period whose to-date is on or before the
 * sheet's today, their cut as it stood at the end of that period (empty when there was none) — or, for
 * a closed or soft-closed period, their cut fixed when it was closed (live again once reopened).
 */
function PoolRow({ sheetId, user, pool, pools, past, history }: {
  sheetId: string; user: string; pool: Pool; pools: Pool[]; past: Period[]; history: Record<string, Pool[]>;
}) {
  const fig = useFigure();
  const people = usePeople(sheetId).data ?? [];
  const queryClient = useQueryClient();
  const [chosen, setChosen] = useState('');
  const [share, setShare] = useState('');
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [add, submit] = useSubmitOnce({
    mutationFn: (body: {
      personId: number | null;
      poolName: string | null;
      share: string;
      from: string | null;
      to: string | null;
      user: string;
    }) =>
      postJson(
        `/api/sheets/${encodeURIComponent(sheetId)}/pools/${encodeURIComponent(pool.name)}/members`,
        body,
      ),
    onSuccess: () => {
      // Clear the entry first, and do not hold the entry until every pool query (the per-period
      // history too) has been re-read: the next member may be chosen as soon as this one shows.
      setChosen('');
      setShare('');
      setFrom('');
      setTo('');
      void queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });

  return (
    <tr data-testid={`pool-row-${pool.name}`}>
      <td data-testid="pool-name">{pool.name}</td>
      <td data-testid="pool-total-share">{fig(pool.totalShare)}</td>
      <td data-testid="pool-balanced">{pool.balanced ? 'yes' : 'no'}</td>
      <td>
        <ul>
          {pool.members.map((m) => (
            <li
              key={m.poolName === null ? `p${m.personId}` : `pool-${m.poolName}`}
              data-testid={
                m.poolName === null ? `pool-member-${pool.name}-${m.personId}` : `pool-member-${pool.name}-pool-${m.poolName}`
              }
            >
              <span data-testid="pool-member-name">{m.poolName === null ? m.name : `pool:${m.poolName}`}</span>{' '}
              <span data-testid="pool-share">{fig(m.share)}</span>{' '}
              <span data-testid="pool-cut">{fig(m.cut ?? '')}</span>
              {past.map((period) => (
                <Fragment key={period.id}>
                  {' '}
                  <span data-testid={`pool-cut-${period.name}`} title={`Cut at the end of ${period.name}`}>
                    {fig(
                      period.closed || period.softClosed
                        ? (period.poolCuts?.[memberKey(pool, m)] ?? '')
                        : cutThen(history[period.to], pool, m),
                    )}
                  </span>
                </Fragment>
              ))}
              {(m.from !== null || m.to !== null) && (
                <span data-testid="pool-member-dates">
                  {' '}
                  ({m.from ?? '…'} to {m.to ?? 'open'}){!m.inForce && ' — not in force today'}
                </span>
              )}
              {m.retired && ' (retired)'}
            </li>
          ))}
        </ul>
      </td>
      <td>
        {!pool.crew && (
          <>
            <select
              data-testid="pool-member-select"
              aria-label={`Member for ${pool.name}`}
              value={chosen}
              onChange={(e) => {
                add.reset();
                setChosen(e.target.value);
              }}
            >
              <option value="">Choose a person or pool</option>
              {people.map((p) => (
                <option key={p.id} value={String(p.id)}>
                  {p.name}
                </option>
              ))}
              {pools.filter((p) => !p.crew).map((p) => (
                <option key={`pool-${p.id}`} value={`pool:${p.name}`}>
                  {`pool:${p.name}`}
                </option>
              ))}
            </select>{' '}
            <input
              data-testid="pool-member-share"
              aria-label={`Share in ${pool.name}`}
              placeholder="Share %"
              inputMode="decimal"
              value={share}
              onChange={(e) => {
                add.reset();
                setShare(e.target.value);
              }}
            />{' '}
            <input
              type="date"
              data-testid="pool-member-from"
              aria-label={`Member of ${pool.name} from`}
              value={from}
              onChange={(e) => {
                add.reset();
                setFrom(e.target.value);
              }}
            />{' '}
            <input
              type="date"
              data-testid="pool-member-to"
              aria-label={`Member of ${pool.name} to`}
              value={to}
              onChange={(e) => {
                add.reset();
                setTo(e.target.value);
              }}
            />{' '}
            <button
              type="button"
              data-testid="pool-member-add"
              disabled={add.isPending}
              onClick={() =>
                submit({
                  personId: chosen === '' || chosen.startsWith('pool:') ? null : Number(chosen),
                  poolName: chosen.startsWith('pool:') ? chosen.slice('pool:'.length) : null,
                  share: share.trim(),
                  from: from.trim() || null,
                  to: to.trim() || null,
                  user,
                })
              }
            >
              Add member
            </button>
            {add.isError && (
              <span role="alert" data-testid="pool-error">
                {' '}
                The member could not be added: choose a person not already in the pool, or a pool not already in a
                pool that does not contain this one and keeps a chain of pools at most three deep, with a share
                above 0.00 and at most 100.00 (two decimals), and a to-date not before the from-date.
              </span>
            )}
          </>
        )}
      </td>
    </tr>
  );
}

/**
 * The sheet's pools (one row each, in the order added) and the form that adds one. A blank name, one
 * already on the sheet (after trimming) or a user who may not edit is refused with the form's error,
 * which goes as soon as the form is changed or submitted again.
 */
function Pools({ sheetId, user }: { sheetId: string; user: string }) {
  const list = usePools(sheetId);
  const today = useSheetToday(sheetId);
  const past = (usePeriods(sheetId).data ?? []).filter((p) => today !== undefined && p.to <= today);
  const history = usePoolsAt(sheetId, [...new Set(past.map((p) => p.to))]);
  const [name, setName] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; user: string }) =>
      postJson<Pool>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
      setName('');
    },
  });

  return (
    <section>
      <h2>Pools</h2>
      <ExportPools sheetId={sheetId} />
      <table>
        <tbody>
          {(list.data ?? []).map((p) => (
            <PoolRow key={`${p.crew ? 'crew' : 'pool'}-${p.id}`} sheetId={sheetId} user={user} pool={p} pools={list.data ?? []} past={past} history={history} />
          ))}
        </tbody>
      </table>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ name: name.trim(), user });
        }}
      >
        <input
          data-testid="pool-form-name"
          aria-label="Pool name"
          placeholder="Pool name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="pool-form-submit" disabled={save.isPending}>
          Add pool
        </button>
        {save.isError && (
          <span role="alert" data-testid="pool-form-error">
            {' '}
            The pool could not be added: it needs a name not already on the sheet as a pool or a crew.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 9.6, Component: Pools });
