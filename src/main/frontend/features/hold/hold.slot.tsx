import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { peopleKey, peoplePath } from '../people/people';
import type { Person } from '../people/people';
import { dueKey } from '../due/due';
import { claimsRootKey } from '../claims/claims';

/**
 * A person's hold: held yes/no, and the control that puts them on hold or takes them off it. While
 * held, their OPEN and PENDING claims count in no live total, so the totals are re-read after a press.
 */
function HoldCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  const hold = useMutation({
    onSettled: once.release,
    mutationFn: () => postJson<Person>(`${peoplePath(sheet)}/${person.id}/hold`, { user }),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: claimsRootKey(sheet) }),
      ]);
    },
    onError: () => setError(person.held ? 'This person could not be released.' : 'This person could not be held.'),
  });

  const press = () => {
    setError('');
    if (!once.take()) return;
    hold.mutate();
  };

  return (
    <td>
      <span data-testid="person-hold">{person.held ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="person-hold-toggle" disabled={hold.isPending} onClick={press}>
        {person.held ? 'Release' : 'Hold'}
      </button>
      {error && (
        <p role="alert" data-testid="person-error">
          {error}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 35, Component: () => <th>On hold</th> }),
  PersonCells.fill({ order: 35, Component: HoldCell }),
];
