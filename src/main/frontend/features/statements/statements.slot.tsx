import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useStatements, useTakeStatement } from './useStatements';

function StatementHead() {
  return <th>Statements</th>;
}

/**
 * The person's statements: how many were taken, the last one's due-total and date (blank before
 * the first), and the button that takes one. A refused statement shows the person's error, which
 * the next press clears.
 */
function PersonStatements({ sheetId, personId }: { sheetId: string; personId: number }) {
  const summary = (useStatements(sheetId).data ?? []).find((s) => s.personId === personId);
  const take = useTakeStatement(sheetId, personId);
  const takeOnce = useSubmitOnce(take);
  const touchRow = usePersonRowAction(sheetId, personId, take.reset);
  return (
    <td data-testid="person-statements">
      <span data-testid="person-statement-count">{summary?.count ?? 0}</span>{' '}
      last <span data-testid="person-stated-total">{summary ? (summary.dueTotal ?? 'n/a') : ''}</span>{' '}
      on <span data-testid="person-statement-date">{summary?.date ?? ''}</span>{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          touchRow();
          takeOnce(undefined);
        }}
      >
        Statement
      </button>
      {take.isError && (
        <p role="alert" data-testid="person-error">
          The statement could not be taken.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 30, Component: StatementHead }),
  PersonRow.fill({ order: 30, Component: PersonStatements }),
];
