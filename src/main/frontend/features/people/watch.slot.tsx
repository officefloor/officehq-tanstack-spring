import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { usePersonRowAction } from './usePersonRowAction';
import { type PersonView } from './usePeople';
import { useWatched, watchedKey } from './useWatched';

function WatchHead() {
  return <th>Watched</th>;
}

// Whether the signed-in user watches the person, and the button that toggles it. Each user keeps
// their own watches; a watcher is told (in the audit file) when the person's claim is settled.
function PersonWatch({ sheetId, user, person }: { sheetId: string; user: string; person: PersonView }) {
  const queryClient = useQueryClient();
  const watched = useWatched(sheetId, user);
  const on = (watched.data ?? []).includes(person.id);

  const watch = useSingleFlightMutation({
    mutationFn: (next: boolean) =>
      postJson<PersonView>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/watch`, {
        on: next,
        user,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: watchedKey(sheetId, user) });
    },
  });

  const announce = usePersonRowAction(person.id, watch.reset);

  return (
    <td>
      <span data-testid="person-watched">{on ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={watch.isPending || watched.data === undefined}
        onClick={() => {
          announce();
          watch.reset();
          watch.mutate(!on);
        }}
      >
        {on ? 'Unwatch' : 'Watch'}
      </button>
      {watch.isError && (
        <p role="alert" data-testid="person-error">
          The watch could not be changed.
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 55, Component: WatchHead }),
  PersonCells.fill({ order: 55, Component: PersonWatch }),
];
