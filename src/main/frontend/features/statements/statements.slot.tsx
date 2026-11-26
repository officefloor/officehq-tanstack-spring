import { useFigure } from '../locale/useLocale';
import { useColumnShown } from '../columns/useColumns';
import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { claimsKey } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { useRowAction } from '../people/useRowAction';
import { statementsKey, useStatements } from './useStatements';
import { ExportStatement } from './ExportStatement';

/**
 * A person's statements: how many, the last one's due-total and date, and the button that takes
 * one. Taking one binds their counting claims to the figures they show then, so the claims are
 * re-read with the statements. A refused statement shows the person's error, which goes as soon as
 * the next action on the row is taken. A steward may cancel the person's last statement, freeing
 * the claims it bound. A date beside the button takes the statement as of that date (on or before
 * the sheet's today; blank: now): the claims are bound to their figures as they stood at its end.
 * Each statement still standing is listed, oldest first by the day it was taken, as its date and
 * due-total; those a merge or a transfer brought over fall in among them by date.
 */
function PersonStatements({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const shown = useColumnShown(sheetId, user);
  const fig = useFigure();
  const summary = useStatements(sheetId).data?.find((s) => s.personId === person.id);
  const [asOf, setAsOf] = useState('');
  const queryClient = useQueryClient();
  const take = useMutation({
    mutationFn: (body: { user: string; asOf: string | null }) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements`, body),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
      ]);
    },
    // The date was for that statement alone, taken or refused: the next one starts blank (now).
    onSettled: () => setAsOf(''),
  });
  const taken = useRowAction(person.id, take.reset);
  const cancel = useMutation({
    mutationFn: () =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/statements/cancel`, { user }),
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
      ]),
  });
  const cancelled = useRowAction(person.id, cancel.reset);

  return (
    <>
      {shown('statement-count') && <td data-testid="person-statement-count">{summary?.count ?? 0}</td>}
      {shown('stated-total') && <td data-testid="person-stated-total">{fig(summary ? (summary.lastDueTotal ?? 'n/a') : '')}</td>}
      {shown('statement-date') && <td data-testid="person-statement-date">{summary?.lastDate ?? ''}</td>}
      <td>
        <ul>
          {(summary?.lines ?? []).map((l, i) => (
            <li key={i} data-testid="person-statement-line-line">
              {l.date} {fig(l.dueTotal ?? 'n/a')}
            </li>
          ))}
        </ul>
      </td>
      <td>
        <input
          type="date"
          data-testid="person-statement-asof"
          aria-label="Statement as of"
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
          onClick={() => {
            taken();
            take.mutate({ user, asOf: asOf.trim() || null });
          }}
        >
          Statement
        </button>
        <button
          type="button"
          data-testid="person-unstate"
          disabled={cancel.isPending}
          onClick={() => {
            cancelled();
            cancel.mutate();
          }}
        >
          Cancel statement
        </button>
        <ExportStatement sheetId={sheetId} person={person} />
        {take.isError && (
          <span role="alert" data-testid="person-error"> The statement could not be taken.</span>
        )}
        {cancel.isError && (
          <span role="alert" data-testid="person-error"> The statement could not be cancelled.</span>
        )}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 20,
    Component: ({ sheetId, user }: { sheetId: string; user: string }) => {
      const shown = useColumnShown(sheetId, user);
      return (
      <>
        {shown('statement-count') && <th>Statements</th>}
        {shown('stated-total') && <th>Stated total</th>}
        {shown('statement-date') && <th>Stated on</th>}
        <th>Statement lines</th>
        <th />
      </>
      );
    },
  }),
  PersonCells.fill({ order: 20, Component: PersonStatements }),
];
