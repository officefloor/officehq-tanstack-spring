import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import type { Person } from '../people/people';
import { useRowError } from '../people/rowError';
import { useWatches, watchesKey } from './watch';

function WatchedHead() {
  return <th>Watched</th>;
}

/** Whether the signed-in user watches the person, and the toggle that starts or stops it. */
function PersonWatch({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const watches = useWatches(sheetId, user);
  const watched = (watches.data ?? []).includes(person.id);
  const { error, setError, act } = useRowError(person.id);
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const toggle = useMutation({
    mutationFn: (on: boolean) =>
      putJson(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/watch`, { user, on }),
    onSettled: () => queryClient.invalidateQueries({ queryKey: watchesKey(sheetId, user) }),
    onError: () => setError('That watch could not be changed.'),
  });
  return (
    <td>
      watched <span data-testid="person-watched">{watches.data ? (watched ? 'yes' : 'no') : ''}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={toggle.isPending || !watches.data}
        onClick={() => {
          act();
          once(() => toggle.mutateAsync(!watched));
        }}
      >
        {watched ? 'Unwatch' : 'Watch'}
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
  PeopleHead.fill({ order: 75, Component: WatchedHead }),
  PersonRow.fill({ order: 75, Component: PersonWatch }),
];
