import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';
import { claimsKey } from '../claims/claims';
import { statementsKey, useStatements } from './statements';
import type { Statement } from './statements';

// Statements: a person's statement button, which records their due-total now and binds each of
// their counting claims to the figure it has now; and on the row their statement count, the last
// statement's due-total and its date. A steward can cancel the last statement: the claims it bound
// are live again and the row shows the statement before it.

function StatementHeads() {
  return (
    <>
      <th>Statements</th>
      <th>Stated total</th>
      <th>Stated on</th>
      <th />
    </>
  );
}

function PersonStatements({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const statements = useStatements();
  const queryClient = useQueryClient();
  const take = useMutation({
    mutationFn: () =>
      postJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/statement`, { by: user }),
    onSettled: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheet) }),
      ]);
    },
  });
  const run = useRowAction(`person-${person.id}`, take);
  const cancel = useMutation({
    mutationFn: () =>
      postJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/statement/cancel`, {
        by: user,
      }),
    onSettled: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheet) }),
      ]);
    },
  });
  const runCancel = useRowAction(`person-${person.id}`, cancel);

  const mine = (statements.data ?? []).filter((s) => s.personId === person.id);
  const last = mine.length > 0 ? mine[mine.length - 1] : undefined;
  return (
    <>
      <td data-testid="person-statement-count">{statements.isSuccess ? mine.length : ''}</td>
      <td data-testid="person-stated-total">{last?.dueTotal ?? ''}</td>
      <td data-testid="person-statement-date">{last?.date ?? ''}</td>
      <td>
        <button type="button" data-testid="person-statement" disabled={take.isPending} onClick={() => run(undefined)}>
          Statement
        </button>
        <button
          type="button"
          data-testid="person-unstate"
          disabled={cancel.isPending}
          onClick={() => runCancel(undefined)}
        >
          Cancel statement
        </button>
        {take.isError && <span data-testid="person-error">The statement could not be taken.</span>}
        {cancel.isError && <span data-testid="person-error">The statement could not be cancelled.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 30, Component: StatementHeads }),
  PersonColumns.fill({ order: 30, Component: PersonStatements }),
];
