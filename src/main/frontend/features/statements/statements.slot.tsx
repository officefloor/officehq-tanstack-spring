import { useState } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useColumnShown } from '../columns/useColumns';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useCancelStatement, useStatements, useTakeStatement } from './useStatements';
import { Fig } from '../locale/Fig';

function StatementHead() {
  return <th>Statements</th>;
}

/**
 * The person's statements: how many were taken, the last one's due-total and date (blank before
 * the first), one line per statement still standing (oldest first: its date and due-total), the date a statement is taken as of (blank: now) beside the button that takes one,
 * and the button that cancels the last one. The date is cleared once the button is pressed. A refused
 * statement or cancel shows the person's error, which the next action on the row clears.
 */
function PersonStatements({ sheetId, personId }: { sheetId: string; personId: number }) {
  const summary = (useStatements(sheetId).data ?? []).find((s) => s.personId === personId);
  const take = useTakeStatement(sheetId, personId);
  const [asOf, setAsOf] = useState('');
  const takeOnce = useSubmitOnce(take);
  const cancel = useCancelStatement(sheetId, personId);
  const cancelOnce = useSubmitOnce(cancel);
  const touchRow = usePersonRowAction(sheetId, personId, () => {
    take.reset();
    cancel.reset();
  });
  const showCount = useColumnShown(sheetId, 'statement-count');
  const showStated = useColumnShown(sheetId, 'stated-total');
  const showDate = useColumnShown(sheetId, 'statement-date');
  return (
    <td data-testid="person-statements">
      {showCount && <><span data-testid="person-statement-count">{summary?.count ?? 0}</span>{' '}</>}
      {showStated && <>last <span data-testid="person-stated-total"><Fig v={summary ? (summary.dueTotal ?? 'n/a') : ''} /></span>{' '}</>}
      {showDate && <>on <span data-testid="person-statement-date">{summary?.date ?? ''}</span>{' '}</>}
      <ul data-testid="person-statement-lines">
        {(summary?.lines ?? []).map((line, i) => (
          <li key={i} data-testid="person-statement-line-line">
            {line.date} <Fig v={line.dueTotal ?? 'n/a'} />
          </li>
        ))}
      </ul>
      <input
        data-testid="person-statement-asof"
        placeholder="as of yyyy-mm-dd"
        value={asOf}
        onChange={(e) => {
          take.reset();
          setAsOf(e.target.value);
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          touchRow();
          takeOnce(asOf.trim());
          setAsOf('');
        }}
      >
        Statement
      </button>{' '}
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          touchRow();
          cancelOnce(undefined);
        }}
      >
        Cancel statement
      </button>
      {take.isError && (
        <p role="alert" data-testid="person-error">
          The statement could not be taken.
        </p>
      )}
      {cancel.isError && (
        <p role="alert" data-testid="person-error">
          The statement could not be cancelled.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 30, Component: StatementHead }),
  PersonRow.fill({ order: 30, Component: PersonStatements }),
];
