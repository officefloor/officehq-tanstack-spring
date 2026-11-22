import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from '../people/people';
import { usePersonError } from '../people/personError';
import { useWatches, watchesKey, watchPath } from './watch';

/**
 * Whether the signed-in user watches the person (yes/no), and the toggle that starts or stops it.
 * Watches are per user: each user sees only their own.
 */
function WatchCell({ user, sheet, person }: { user: string; sheet: string; person: Person }) {
  const queryClient = useQueryClient();
  const watches = useWatches(sheet, user);
  const watched = (watches.data ?? []).includes(person.id);
  const [error, setError] = usePersonError(sheet, person.id);
  const once = useSubmitOnce();

  const toggle = useMutation({
    onSettled: once.release,
    mutationFn: (on: boolean) => postJson<number[]>(watchPath(sheet, person.id), { user, watched: on }),
    onSuccess: (ids) => {
      queryClient.setQueryData(watchesKey(sheet, user), ids);
    },
    onError: () => setError('This person could not be watched or unwatched.'),
  });

  const press = () => {
    setError('');
    if (!watches.isSuccess || !once.take()) return;
    toggle.mutate(!watched);
  };

  return (
    <td>
      <span data-testid="person-watched">{watched ? 'yes' : 'no'}</span>{' '}
      <button type="button" data-testid="person-watch" disabled={toggle.isPending || !watches.isSuccess} onClick={press}>
        {watched ? 'Unwatch' : 'Watch'}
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
  PersonColumns.fill({ order: 90, Component: () => <th>Watched</th> }),
  PersonCells.fill({ order: 90, Component: WatchCell }),
];
