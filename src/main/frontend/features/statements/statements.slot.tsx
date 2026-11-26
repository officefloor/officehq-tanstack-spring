import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { useColumnShown } from '../people/columns';
import { usePersonRowAction } from '../people/usePersonRowAction';
import type { PersonView } from '../people/usePeople';
import { claimsKey } from '../claims/useClaims';
import { statementsKey, useStatements, type StatementView } from './useStatements';

function StatementsHead() {
  return <th>Statements</th>;
}

// A person's statements: how many were taken, the last one's due-total and date, and the date and button
// that take one (binding their counting claims to the figures they show now, or — with a date on or before
// the sheet's today — to the figures they had at the end of that date; a blank date takes it now).
function PersonStatements({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const showCount = useColumnShown(user, 'statement-count');
  const showTotal = useColumnShown(user, 'stated-total');
  const showDate = useColumnShown(user, 'statement-date');
  const statements = useStatements(sheetId);
  const mine = (statements.data ?? []).filter((s) => s.personId === person.id);
  const last = mine[mine.length - 1];
  // One line per statement still standing, oldest first by its date (taken in turn on the same date), so
  // statements a merge or a transfer brought over sit among the person's own.
  const lines = [...mine].sort((a, b) => a.date.localeCompare(b.date) || a.id - b.id);
  const queryClient = useQueryClient();
  const [asOf, setAsOf] = useState('');

  const take = useSingleFlightMutation({
    mutationFn: (date: string) =>
      postJson<StatementView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements`,
        { user, asOf: date || null },
      ),
    // The date typed is for this one take: it never carries into the next, taken or refused.
    onSettled: () =>
      Promise.all([
        setAsOf(''),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]),
  });

  const cancel = useSingleFlightMutation({
    mutationFn: () =>
      postJson<StatementView>(
        `/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements/cancel`,
        { user },
      ),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]),
  });

  const resetAll = () => {
    take.reset();
    cancel.reset();
  };
  const announce = usePersonRowAction(person.id, resetAll);

  return (
    <td>
      {showCount && <span data-testid="person-statement-count">{mine.length}</span>}{' '}
      {showTotal && <span data-testid="person-stated-total">{last?.dueTotal ?? ''}</span>}{' '}
      {showDate && <span data-testid="person-statement-date">{last?.date ?? ''}</span>}{' '}
      {lines.map((s) => (
        <div key={s.id} data-testid="person-statement-line-line">
          {s.date} {s.dueTotal}
        </div>
      ))}
      <input
        type="date"
        data-testid="person-statement-asof"
        aria-label="Statement as of"
        value={asOf}
        onChange={(e) => {
          setAsOf(e.target.value);
          resetAll();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          announce();
          resetAll();
          take.mutate(asOf.trim());
        }}
      >
        Statement
      </button>{' '}
      <button
        type="button"
        data-testid="person-unstate"
        disabled={cancel.isPending}
        onClick={() => {
          announce();
          resetAll();
          cancel.mutate();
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
  PersonHead.fill({ order: 30, Component: StatementsHead }),
  PersonCells.fill({ order: 30, Component: PersonStatements }),
];
