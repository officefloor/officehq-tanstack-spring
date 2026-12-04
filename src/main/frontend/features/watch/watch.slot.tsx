import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import type { Person } from '../people/peopleQuery';
import { useRowError } from '../people/rowError';
import { putWatch, useWatches, watchesKey } from './watchQuery';

// The "Watched" column of the people table: whether the signed-in user watches the person, and the
// button that starts or stops watching. Each watcher is told (audited NOTIFY) when one of the
// person's claims is settled, approved or re-settled.
function WatchCell({ person, sheetId, user }: { person: Person; sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const watches = useWatches(sheetId, user);
  const [error, setError] = useRowError(person.id);
  const watched = watches.data?.includes(person.id) ?? false;

  const toggle = useSingleMutation({
    mutationFn: (on: boolean) => putWatch(sheetId, person.id, on, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: watchesKey(sheetId, user) });
    },
    onError: () => setError('The watch could not be changed.'),
  });

  return (
    <td>
      <span data-testid="person-watched">{watches.data ? (watched ? 'yes' : 'no') : ''}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={toggle.isPending || !watches.data}
        onClick={() => {
          setError('');
          toggle.mutate(!watched);
        }}
      >
        {watched ? 'Unwatch' : 'Watch'}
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
  PersonColumnHeads.fill({ order: 55, Component: () => <th>Watched</th> }),
  PersonColumnCells.fill({ order: 55, Component: WatchCell }),
];
