import { useEffect, useRef } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';

function MoveHead() {
  return <th>Move</th>;
}

/** Up and down buttons that swap the person with the one above or below in the list. The top
 *  person cannot move up nor the bottom one down: refused with an error on the row. */
function PersonMove({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const move = useMutation({
    mutationFn: (direction: 'up' | 'down') =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/move`, {
        user,
        direction,
      }),
    // The list order drives the rollup lines and every list-order action: re-read the whole sheet.
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
    onError: () => setError('That person cannot move that way.'),
  });
  // A refused move is cleared by the next action taken anywhere on the person's row (editing or
  // acting on one of their claims, selecting them, ...), not only by the row's own actions.
  const cell = useRef<HTMLTableCellElement>(null);
  useEffect(() => {
    const row = cell.current?.closest('tr');
    if (!row || !error) return;
    const clear = (e: Event) => {
      if (!cell.current?.contains(e.target as Node)) setError('');
    };
    row.addEventListener('click', clear, true);
    row.addEventListener('input', clear, true);
    return () => {
      row.removeEventListener('click', clear, true);
      row.removeEventListener('input', clear, true);
    };
  }, [error, setError]);
  const press = (direction: 'up' | 'down') => {
    act();
    once(() => move.mutateAsync(direction));
  };
  return (
    <td ref={cell}>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => press('up')}>
        Up
      </button>{' '}
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => press('down')}>
        Down
      </button>
      {error && (
        <span role="alert" data-testid="person-error">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 2, Component: MoveHead }),
  PersonRow.fill({ order: 2, Component: PersonMove }),
];
