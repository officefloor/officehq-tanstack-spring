import { Col } from '../people/columns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';
import { claimsKey } from '../claims/claims';
import { statementsKey, useStatements } from './statements';
import type { Statement } from './statements';
import { useFig } from '../locale/locale';

// Statements: a person's statement button, which records their due-total now and binds each of
// their counting claims to the figure it has now — or, with a date entered beside it (on or before
// the sheet's today), as of the end of that date, the row then showing that date; and on the row their statement count, the last
// statement's due-total and its date. A steward can cancel the last statement: the claims it bound
// are live again and the row shows the statement before it. A merge or a transfer carries the
// other person's statements to the receiving person, before their own (their last stays theirs).
// The row also lists every standing statement, one line each, oldest first by date: <date> <due-total>.

function StatementHeads() {
  return (
    <>
      <th>Statements</th>
      <th>Stated total</th>
      <th>Stated on</th>
      <th>Statement lines</th>
      <th />
    </>
  );
}

function PersonStatements({ person }: { person: Person }) {
  const fig = useFig();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const statements = useStatements();
  const queryClient = useQueryClient();
  const [asOf, setAsOf] = useState('');
  const take = useMutation({
    mutationFn: (date: string) =>
      postJson<Statement>(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/statement`, {
        by: user,
        asOf: date.trim(),
      }),
    onSettled: async () => {
      // the date typed goes with this attempt, taken or refused: it never carries into the next one
      setAsOf('');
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
  // one line per standing statement, oldest first by its date; a tie keeps the order they stand in
  const lines = mine
    .map((s, i) => ({ s, i }))
    .sort((a, b) => (a.s.date < b.s.date ? -1 : a.s.date > b.s.date ? 1 : a.i - b.i))
    .map(({ s }) => s);
  return (
    <>
      <Col k="statement-count"><td data-testid="person-statement-count">{statements.isSuccess ? mine.length : ''}</td></Col>
      <Col k="stated-total"><td data-testid="person-stated-total">{fig(last?.dueTotal ?? '')}</td></Col>
      <Col k="statement-date"><td data-testid="person-statement-date">{last?.date ?? ''}</td></Col>
      <td data-testid="person-statement-lines">
        {lines.map((s) => (
          <div key={s.id} data-testid="person-statement-line-line">
            {s.date} {fig(s.dueTotal)}
          </div>
        ))}
      </td>
      <td>
        <input
          data-testid="person-statement-asof"
          placeholder="as of yyyy-mm-dd"
          value={asOf}
          onChange={(e) => {
            setAsOf(e.target.value);
            take.reset();
          }}
        />
        <button type="button" data-testid="person-statement" disabled={take.isPending} onClick={() => run(asOf)}>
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
        {take.isError && <span data-testid="person-error">The statement could not be taken (check the date).</span>}
        {cancel.isError && <span data-testid="person-error">The statement could not be cancelled.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 30, Component: StatementHeads }),
  PersonColumns.fill({ order: 30, Component: PersonStatements }),
];
