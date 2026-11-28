import { useMutation, useQueryClient } from '@tanstack/react-query';
import { deleteJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { claimsKey } from '../claims/claims';
import { NA } from '../rates/rates';
import { usePersonRowAction } from '../people/rowAction';
import { statementsKey, useStatements, type Statement } from './statements';

function StatementHead() {
  return <th>Statements</th>;
}

// A person's statements: how many have been taken, the last one's due-total and date, and the button that takes
// one — binding their counted claims to the figures they have now.
function PersonStatement({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const statements = useStatements(sheet);
  const mine = (statements.data ?? []).filter((s) => s.personId === personId);
  const last = mine.at(-1);
  const once = useSubmitOnce();
  const take = useMutation({
    mutationFn: () =>
      postJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/statements`, {}),
    onSuccess: async () => {
      await Promise.all([
        qc.invalidateQueries({ queryKey: statementsKey(sheet) }),
        qc.invalidateQueries({ queryKey: claimsKey(sheet) }),
      ]);
    },
  });
  // a steward cancels the person's last statement: the claims it bound are live again
  const cancel = useMutation({
    mutationFn: () =>
      deleteJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/statements/last`),
    onSuccess: async () => {
      await Promise.all([
        qc.invalidateQueries({ queryKey: statementsKey(sheet) }),
        qc.invalidateQueries({ queryKey: claimsKey(sheet) }),
      ]);
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, () => {
    take.reset();
    cancel.reset();
  });

  return (
    <td>
      <span data-testid="person-statement-count">{mine.length}</span>{' '}
      <span data-testid="person-stated-total">{last ? (last.dueTotal ?? NA) : ''}</span>{' '}
      <span data-testid="person-statement-date">{last?.date ?? ''}</span>{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() =>
          once(() => {
            take.reset();
            cancel.reset();
            rowActionTaken();
            return take.mutateAsync();
          })
        }
      >
        Statement
      </button>{' '}
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() =>
          once(() => {
            take.reset();
            cancel.reset();
            rowActionTaken();
            return cancel.mutateAsync();
          })
        }
      >
        Cancel statement
      </button>
      {cancel.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The statement could not be cancelled.
        </span>
      )}
      {take.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The statement could not be taken.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 25, Component: StatementHead }),
  PersonCells.fill({ order: 25, Component: PersonStatement }),
];
