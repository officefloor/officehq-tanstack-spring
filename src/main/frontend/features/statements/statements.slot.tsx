import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';
import { claimsKey } from '../claims/claimsQuery';
import { cancelStatement, statementsKey, takeStatement, useStatements } from './statementsQuery';

// The "Statements" column of the people table: the button that takes a statement, how many have
// been taken, and the last one's due-total and date.
function StatementCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const statements = useStatements(sheetId, user);
  const [error, setError] = useRowError(person.id);
  const mine = statements.data?.find((s) => s.personId === person.id);

  const take = useSingleMutation({
    mutationFn: () => takeStatement(sheetId, person.id, user),
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
      ]),
    onError: () => setError('The statement could not be taken.'),
  });

  const cancel = useSingleMutation({
    mutationFn: () => cancelStatement(sheetId, person.id, user),
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
      ]),
    onError: () => setError('The statement could not be cancelled.'),
  });

  return (
    <td>
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          setError('');
          take.mutate();
        }}
      >
        Statement
      </button>{' '}
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          setError('');
          cancel.mutate();
        }}
      >
        Cancel statement
      </button>{' '}
      <span data-testid="person-statement-count">{statements.data ? (mine?.count ?? 0) : ''}</span>{' '}
      <span data-testid="person-stated-total">{mine?.dueTotal ?? ''}</span>{' '}
      <span data-testid="person-statement-date">{mine?.date ?? ''}</span>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 30, Component: () => <th>Statements</th> }),
  PersonColumnCells.fill({ order: 30, Component: StatementCell }),
];
