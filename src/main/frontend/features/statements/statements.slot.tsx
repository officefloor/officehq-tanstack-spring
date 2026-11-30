import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from '../people/rowAction';
import { NA } from '../rates/rates';
import { useCancelStatement, useStatements, useTakeStatement } from './statements';

/** A person's statements: the buttons that take one and cancel the last, how many were taken, and the last one's due-total and date. */
function PersonStatements({ sheet, personId }: { sheet: string; personId: number }) {
  const statements = useStatements(sheet);
  const take = useTakeStatement(sheet, personId);
  const cancel = useCancelStatement(sheet, personId);
  const acted = useRowAction(personId, () => {
    take.reset();
    cancel.reset();
  });
  const mine = statements.data?.find((s) => s.personId === personId);
  return (
    <td>
      Statements <span data-testid="person-statement-count">{statements.data ? (mine?.count ?? 0) : ''}</span>{' '}
      Last <span data-testid="person-stated-total">{mine ? (mine.lastDueTotal ?? NA) : ''}</span>{' '}
      on <span data-testid="person-statement-date">{mine?.lastDate ?? ''}</span>{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          acted();
          take.mutate();
        }}
      >
        Statement
      </button>
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          acted();
          cancel.mutate();
        }}
      >
        Cancel statement
      </button>
      {(take.isError || cancel.isError) && (
        <p data-testid="person-error">
          {take.isError ? 'Could not take the statement.' : 'Could not cancel the statement.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 20, Component: PersonStatements });
