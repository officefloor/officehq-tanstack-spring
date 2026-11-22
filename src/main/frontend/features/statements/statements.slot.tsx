import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { claimsRootKey } from '../claims/claims';
import { dueKey } from '../due/due';
import { statementCancelPath, statementPath, statementsKey, useStatements } from './statements';
import type { StatementSummary } from './statements';
import { usePersonError } from '../people/personError';

/**
 * A person's statements: how many were taken, the last one's due-total and date, and the button
 * that takes the next one (binding their counting claims to the figures they have now), and the
 * one that cancels the last (a steward only), freeing the claims it bound.
 */
function StatementCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const statements = useStatements(sheet);
  const queryClient = useQueryClient();
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const take = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<StatementSummary>(statementPath(sheet, person.id), { user }),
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
    take.mutate();
  };

  const mine = statements.data?.[person.id];
  return (
    <td>
      <span data-testid="person-statement-count">{statements.data ? (mine?.count ?? 0) : ''}</span>{' '}
      <span data-testid="person-stated-total">{mine?.dueTotal ?? ''}</span>{' '}
      <span data-testid="person-statement-date">{mine?.date ?? ''}</span>{' '}
      <button type="button" data-testid="person-statement" disabled={take.isPending} onClick={press}>
        Statement
      </button>{' '}
      <button type="button" data-testid="person-unstate" disabled={cancel.isPending} onClick={pressCancel}>
        Cancel statement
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
