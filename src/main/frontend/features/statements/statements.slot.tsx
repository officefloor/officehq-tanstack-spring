import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { downloadFile, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { claimsRootKey } from '../claims/claims';
import { dueKey } from '../due/due';
import { statementCancelPath, statementPath, statementsKey, useStatements } from './statements';
import type { StatementSummary } from './statements';
import { usePersonError } from '../people/personError';
import { useColumnShown } from '../columns/columns';

/**
 * A person's statements: how many were taken, the last one's due-total and date, and the button
 * that takes the next one (binding their counting claims to the figures they have now, or as they
 * stood at the end of the date entered beside it), and the
 * one that cancels the last (a steward only), freeing the claims it bound.
 */
function StatementCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const statements = useStatements(sheet);
  const showcount = useColumnShown(user, sheet, 'statement-count');
  const showstated = useColumnShown(user, sheet, 'stated-total');
  const showdate = useColumnShown(user, sheet, 'statement-date');
  const queryClient = useQueryClient();
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();
  // The date the next statement is taken as of; blank takes it now.
  const [asOf, setAsOf] = useState('');

  const take = useMutation({
    onSettled: () => {
      setAsOf('');
      once.release();
    },
    mutationFn: (date: string) =>
      postJson<StatementSummary>(statementPath(sheet, person.id), date ? { user, asOf: date } : { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: () => setError('A statement could not be taken for this person.'),
  });

  const cancel = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<StatementSummary>(statementCancelPath(sheet, person.id), { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
    },
    onError: () => setError('The last statement could not be cancelled (a steward only, and only if there is one).'),
  });

  const pressCancel = () => {
    setError('');
    if (!once.take()) return;
    cancel.mutate();
  };

  const press = () => {
    setError('');
    if (!once.take()) return;
    take.mutate(asOf);
  };

  const exportStatement = () => {
    setError('');
    downloadFile(`${statementPath(sheet, person.id)}/export`, 'statement.csv').catch(() =>
      setError('The statement could not be exported for this person.'),
    );
  };

  const mine = statements.data?.[person.id];
  return (
    <td>
      {showcount && <span data-testid="person-statement-count">{statements.data ? (mine?.count ?? 0) : ''}</span>}{' '}
      {showstated && <span data-testid="person-stated-total">{mine?.dueTotal ?? ''}</span>}{' '}
      {showdate && <span data-testid="person-statement-date">{mine?.date ?? ''}</span>}{' '}
      <ol data-testid="person-statement-line-lines">
        {(mine?.lines ?? []).map((l, i) => (
          <li key={i} data-testid="person-statement-line-line">
            {l.date} {l.dueTotal}
          </li>
        ))}
      </ol>{' '}
      <input
        type="date"
        aria-label="Statement as of"
        data-testid="person-statement-asof"
        value={asOf}
        onChange={(e) => {
          setError('');
          setAsOf(e.target.value);
        }}
      />{' '}
      <button type="button" data-testid="person-statement" disabled={take.isPending} onClick={press}>
        Statement
      </button>{' '}
      <button type="button" data-testid="person-unstate" disabled={cancel.isPending} onClick={pressCancel}>
        Cancel statement
      </button>{' '}
      <button type="button" data-testid="person-export-statement" onClick={exportStatement}>
        Export statement
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 17, Component: () => <th>Statements</th> }),
  PersonCells.fill({ order: 17, Component: StatementCell }),
];
