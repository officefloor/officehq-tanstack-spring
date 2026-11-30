import { useState } from 'react';
import { useColumnShown } from '../people/columns';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from '../people/rowAction';
import { NA } from '../rates/rates';
import { DATE } from '../claims/claims';
import { useCancelStatement, useStatements, useTakeStatement } from './statements';
import { Fig } from '../locale/Fig';

/** A person's statements: the date to take one as of (blank: now), the buttons that take one and cancel the last, how many were taken, and the last one's due-total and date. */
function PersonStatements({ sheet, personId }: { sheet: string; personId: number }) {
  const statements = useStatements(sheet);
  const take = useTakeStatement(sheet, personId);
  const cancel = useCancelStatement(sheet, personId);
  const [asOf, setAsOf] = useState('');
  const [invalid, setInvalid] = useState(false);
  const acted = useRowAction(personId, () => {
    setInvalid(false);
    take.reset();
    cancel.reset();
  });
  const mine = statements.data?.find((s) => s.personId === personId);
  const shown = useColumnShown();
  return (
    <td>
      {shown('statement-count') && <>Statements <span data-testid="person-statement-count"><Fig>{statements.data ? (mine?.count ?? 0) : ''}</Fig></span>{' '}</>}
      {shown('stated-total') && <>Last <span data-testid="person-stated-total"><Fig>{mine ? (mine.lastDueTotal ?? NA) : ''}</Fig></span>{' '}</>}
      {shown('statement-date') && <>on <span data-testid="person-statement-date">{mine?.lastDate ?? ''}</span>{' '}</>}
      {mine && mine.lines.length > 0 && (
        <ol data-testid="person-statement-lines">
          {mine.lines.map((line, i) => (
            <li key={i} data-testid="person-statement-line-line">
              {line.slice(0, line.indexOf(' '))} <Fig>{line.slice(line.indexOf(' ') + 1)}</Fig>
            </li>
          ))}
        </ol>
      )}
      <input
        data-testid="person-statement-asof"
        placeholder="YYYY-MM-DD (now)"
        size={12}
        value={asOf}
        onChange={(e) => {
          setAsOf(e.target.value);
          setInvalid(false);
          take.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          acted();
          const d = asOf.trim();
          if (d !== '' && !DATE.test(d)) {
            setInvalid(true);
            return;
          }
          // the date is for this one take: refused or not, it never carries into the next
          take.mutate(d === '' ? null : d, { onSettled: () => setAsOf('') });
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
      {(invalid || take.isError || cancel.isError) && (
        <p data-testid="person-error">
          {invalid
            ? 'A statement date is YYYY-MM-DD.'
            : take.isError
              ? 'Could not take the statement.'
              : 'Could not cancel the statement.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 20, Component: PersonStatements });
