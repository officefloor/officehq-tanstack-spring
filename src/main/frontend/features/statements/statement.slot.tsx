import { useColumnShown } from '../columns/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { deleteJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { claimsKey } from '../claims/claims';
import { NA } from '../rates/rates';
import { usePersonRowAction } from '../people/rowAction';
import { statementsKey, useStatements, type Statement } from './statements';
import { useFigures } from '../locale/locale';

function StatementHead() {
  return <th>Statements</th>;
}

// A person's statements: how many have been taken, the last one's due-total and date, and the button that takes
// one — binding their counted claims to the figures they have now, or (a date given beside it, on or before the sheet's
// today) to the figures they had at the end of that date.
function PersonStatement({ sheet, personId }: { sheet: string; personId: number }) {
  const showCount = useColumnShown('statement-count');
  const showStated = useColumnShown('stated-total');
  const showDate = useColumnShown('statement-date');
  const fig = useFigures();
  const qc = useQueryClient();
  const statements = useStatements(sheet);
  const mine = (statements.data ?? []).filter((s) => s.personId === personId);
  const last = mine.at(-1);
  // one line per standing statement, oldest first by when it was taken (the sheet's today then — one taken as of an
  // earlier date goes by when it was taken, not that date; those a merge or transfer brought over among them); the
  // sort is stable, so statements taken the same day keep the store's order
  const lines = [...mine].sort((a, b) => (a.takenOn < b.takenOn ? -1 : a.takenOn > b.takenOn ? 1 : 0));
  const once = useSubmitOnce();
  const [asOf, setAsOf] = useState('');
  const take = useMutation({
    mutationFn: (date: string) =>
      postJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/statements`,
        date.trim() === '' ? {} : { asOf: date.trim() }),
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
      {showCount && <><span data-testid="person-statement-count">{mine.length}</span>{' '}</>}
      {showStated && <><span data-testid="person-stated-total">{last ? fig(last.dueTotal ?? NA) : ''}</span>{' '}</>}
      {showDate && <><span data-testid="person-statement-date">{last?.date ?? ''}</span>{' '}</>}
      <div data-testid="person-statement-line">
        {lines.map((s) => (
          <div key={s.id} data-testid="person-statement-line-line">
            {`${s.date} ${fig(s.dueTotal ?? NA)}`}
          </div>
        ))}
      </div>
      <input
        type="date"
        aria-label="Statement as of"
        data-testid="person-statement-asof"
        value={asOf}
        onChange={(e) => {
          setAsOf(e.target.value);
          take.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() =>
          once(() => {
            take.reset();
            cancel.reset();
            rowActionTaken();
            // the date goes with this press only: a later press without one takes the statement now
            const date = asOf;
            setAsOf('');
            return take.mutateAsync(date);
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
