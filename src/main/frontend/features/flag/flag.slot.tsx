import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { flagPerson, peopleKey } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The "Flag" column of the people table: the reason of the person's flag while it is in force (the
// sheet's today on or before its until-date), and a reason and until-date (blank for the sheet's
// today) with the button a steward flags them by. While flagged, only a steward may open their claims.
function FlagCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [reason, setReason] = useState('');
  const [until, setUntil] = useState('');
  const [error, setError] = useRowError(person.id);

  const flag = useSingleMutation({
    mutationFn: (f: { reason: string; until: string }) => flagPerson(sheetId, person.id, f.reason, f.until, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setReason('');
      setUntil('');
    },
    onError: () => setError('The person could not be flagged.'),
  });

  return (
    <td>
      <span data-testid="person-flag-shown">{person.flag ?? ''}</span>{' '}
      <input
        data-testid="person-flag-reason"
        aria-label="Flag reason"
        placeholder="reason"
        value={reason}
        onChange={(e) => {
          setReason(e.target.value);
          setError('');
        }}
      />{' '}
      <input
        data-testid="person-flag-until"
        aria-label="Flag until"
        placeholder="until yyyy-mm-dd"
        value={until}
        onChange={(e) => {
          setUntil(e.target.value);
          setError('');
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-flag"
        disabled={flag.isPending}
        onClick={() => {
          setError('');
          const f = { reason: reason.trim(), until: until.trim() };
          if (f.reason === '') {
            setError('A flag needs a reason.');
            return;
          }
          if (f.until !== '' && !DATE.test(f.until)) {
            setError('A flag date is yyyy-mm-dd.');
            return;
          }
          flag.mutate(f);
        }}
      >
        Flag
      </button>
      {error && (
        <span data-testid="person-error" role="alert">
          {error}
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 46, Component: () => <th>Flag</th> }),
  PersonColumnCells.fill({ order: 46, Component: FlagCell }),
];
