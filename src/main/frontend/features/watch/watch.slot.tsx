import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { getJson, putJson } from '../../api/http';
import { useRowAction } from '../../query/rowAction';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import type { Person } from '../people/people';

// Watching: each signed-in user watches people for themselves. A person's row shows whether the
// signed-in user watches them, and a button that starts or stops watching. A watcher is notified
// (in the audit) when the person's claim is settled, approved or re-settled.

const watchesKey = (sheet: string, user: string) => ['sheet', sheet, 'watches', user] as const;

/** The ids of the people the signed-in user watches on the active sheet. Kept under ['sheet', id]. */
export function useWatches() {
  const [sheet] = useCurrentSheet();
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: watchesKey(sheet, user),
    queryFn: () =>
      getJson<number[]>(`/api/sheets/${encodeURIComponent(sheet)}/watches?user=${encodeURIComponent(user)}`),
    enabled: sheet !== '' && user !== '',
  });
}

function WatchHead() {
  return (
    <>
      <th>Watched</th>
      <th />
    </>
  );
}

function PersonWatch({ person }: { person: Person }) {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const watches = useWatches();
  const watched = watches.data?.includes(person.id);
  const watch = useMutation({
    mutationFn: (on: boolean) =>
      putJson(`/api/sheets/${encodeURIComponent(sheet)}/people/${person.id}/watch`, { watched: on, by: user }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: watchesKey(sheet, user) });
    },
  });
  const run = useRowAction(`person-${person.id}`, watch);

  return (
    <>
      <td data-testid="person-watched">{watched === undefined ? '' : watched ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="person-watch"
          disabled={watch.isPending || watched === undefined}
          onClick={() => run(!watched)}
        >
          {watched ? 'Unwatch' : 'Watch'}
        </button>
        {watch.isError && <span data-testid="person-error">The watch could not be changed.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumnHeads.fill({ order: 50, Component: WatchHead }),
  PersonColumns.fill({ order: 50, Component: PersonWatch }),
];
