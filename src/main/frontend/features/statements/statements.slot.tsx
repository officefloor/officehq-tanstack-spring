import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { ClaimRow } from '../../slots/defs/claimRow';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { claimsKey, useClaims } from '../claims/claims';
import { saveCsv, toCsv } from '../export/export.slot';
import { claimDue, showDue, useFloor, useRateOn } from '../rates/rates';
import { useLate, withLate } from '../terms/terms';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { NA } from '../rates/rates';
import { statementsKey, useStatements } from './statements';
import { useRowError } from '../people/rowError';
import { useShowsColumn } from '../columns/columns';

function StatementsHead() {
  return <th>Statements</th>;
}

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** A person's statement count, the last statement's due-total and date, the button that takes one
 *  (now, or as of the date entered beside it: on or before the sheet's today), and the button that
 *  cancels the last. */
function PersonStatements({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shows = useShowsColumn(sheetId, user);
  const summary = (useStatements(sheetId).data ?? []).find((s) => s.personId === person.id);
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const [asOf, setAsOf] = useState('');
  const claims = useClaims(sheetId);
  const rate = useRateOn(sheetId);
  const floor = useFloor(sheetId);
  const late = useLate(sheetId, user);
  /** The person's statement as CSV: each claim their last statement bound, oldest first (the list
   *  is newest first), with the bound figure as the claim's row shows it. Re-read so it is current. */
  const exportStatement = async () => {
    act();
    const { data } = await claims.refetch();
    const rows = [['number', 'date', 'amount', 'figure', 'status']];
    for (const c of (data ?? []).filter((c) => c.personId === person.id && c.stated).reverse()) {
      rows.push([c.number ?? '', c.date, c.amount, showDue(withLate(c, claimDue(c, person, rate, late.roundsBy), late, floor)), c.status]);
    }
    saveCsv(toCsv(rows), `statement-${sheetId}-${person.id}.csv`);
  };
  const take = useMutation({
    mutationFn: (date: string) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements`, {
        user,
        asOf: date === '' ? null : date,
      }),
    onSuccess: async () => {
      setAsOf('');
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
    onError: () => {
      // The date entered goes with the attempt: a refused one does not carry into the next press.
      setAsOf('');
      setError('That statement could not be taken.');
    },
  });
  const cancel = useMutation({
    mutationFn: () =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements/cancel`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
    onError: () => setError('That statement could not be cancelled.'),
  });
  return (
    <td>
      {shows('statement-count') && (
        <>
        <span data-testid="person-statement-count">{summary?.count ?? 0}</span> stated{' '}
        </>
      )}
      {shows('stated-total') && (
        <>
        <span data-testid="person-stated-total">{summary ? (summary.lastDueTotal ?? NA) : ''}</span>{' '}
        </>
      )}
      {shows('statement-date') && (
        <>
        on <span data-testid="person-statement-date">{summary?.lastDate ?? ''}</span>{' '}
        </>
      )}
      <ol data-testid="person-statement-lines">
        {(summary?.lines ?? []).map((line, i) => (
          <li key={i} data-testid="person-statement-line-line">
            {line}
          </li>
        ))}
      </ol>
      as of{' '}
      <input
        type="date"
        data-testid="person-statement-asof"
        value={asOf}
        onChange={(e) => {
          setAsOf(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          act();
          const date = asOf.trim();
          if (date !== '' && !DATE.test(date)) {
            setError('Enter a date (yyyy-mm-dd).');
            return;
          }
          once(() => take.mutateAsync(date));
        }}
      >
        Statement
      </button>{' '}
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          act();
          once(() => cancel.mutateAsync());
        }}
      >
        Cancel statement
      </button>{' '}
      <button type="button" data-testid="person-export-statement" onClick={() => void exportStatement()}>
        Export statement (CSV)
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

/** Whether the person's last statement bound the claim. */
function ClaimStated({ claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  return (
    <span>
      stated <span data-testid="claim-stated">{claim.stated ? 'yes' : 'no'}</span>
    </span>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 40, Component: StatementsHead }),
  PersonRow.fill({ order: 40, Component: PersonStatements }),
  ClaimRow.fill({ order: 20, Component: ClaimStated }),
];
