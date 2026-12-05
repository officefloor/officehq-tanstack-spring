import { Col } from '../columns/columns';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';
import { claimsKey } from '../claims/claimsQuery';
import { cancelStatement, statementsKey, takeStatement, useStatements } from './statementsQuery';
import { useClaims } from '../claims/claimsQuery';
import { gradeOn } from '../people/peopleQuery';
import { claimDue, claimRate, useRates } from '../rates/ratesQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import { csvField, download } from '../export/csv';
import { statementCsv } from './statementCsv';

// The "Statements" column of the people table: the button that takes a statement, how many have
// been taken, and the last one's due-total and date. A date beside the button takes the statement
// as of that date (blank: now). Below them, one line per statement still standing, in the order taken.
function StatementCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const statements = useStatements(sheetId, user);
  const [error, setError] = useRowError(person.id);
  const mine = statements.data?.find((s) => s.personId === person.id);
  const [asOf, setAsOf] = useState('');
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  const exportReady = Boolean(claims.data && rates.data && floor && late);

  const take = useSingleMutation({
    mutationFn: (date: string) => takeStatement(sheetId, person.id, user, date),
    onSuccess: () => {
      setAsOf(''); // the date served this statement; the next one is taken now unless a date is given again
      return Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
      ]);
    },
    onError: () => {
      setAsOf(''); // a date typed for a refused statement does not carry into the next one
      setError('The statement could not be taken.');
    },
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
      <input
        aria-label="Statement as of"
        placeholder="as of yyyy-mm-dd"
        data-testid="person-statement-asof"
        value={asOf}
        onChange={(e) => {
          setError('');
          setAsOf(e.target.value);
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-statement"
        disabled={take.isPending}
        onClick={() => {
          setError('');
          take.mutate(asOf);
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
      <button
        type="button"
        data-testid="person-export-statement"
        disabled={!exportReady}
        onClick={() => {
          if (!exportReady) return;
          const figure = (c: Parameters<typeof claimDue>[0]) =>
            claimDue(c, claimRate(rates.data, gradeOn(person, c.date), c), floor!, late!);
          download(`statement-${sheetId}-${person.id}.csv`, statementCsv(person.id, claims.data!, figure, csvField));
        }}
      >
        Export statement (CSV)
      </button>{' '}
      <Col id="statement-count"><span data-testid="person-statement-count">{statements.data ? (mine?.count ?? 0) : ''}</span>{' '}</Col>
      <Col id="stated-total"><span data-testid="person-stated-total">{mine?.dueTotal ?? ''}</span>{' '}</Col>
      <Col id="statement-date"><span data-testid="person-statement-date">{mine?.date ?? ''}</span></Col>
      {mine?.lines.map((l, i) => (
        <div key={i} data-testid="person-statement-line-line">
          {l.date} {l.dueTotal}
        </div>
      ))}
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
