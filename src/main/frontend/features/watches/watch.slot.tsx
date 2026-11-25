import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useRowAction } from '../people/useRowAction';
import type { Person } from '../people/usePeople';
import { useWatches, watchesKey } from './useWatches';

/**
 * Whether the signed-in user watches the person (yes/no), and the toggle that starts or stops it.
 * Watching is each user's own: another user's watch does not show here. A refused toggle shows the
 * row's error, which goes with the next action on the row.
 */
function PersonWatch({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const watched = (useWatches(sheetId, user).data ?? []).includes(person.id);
  const queryClient = useQueryClient();
  const [toggle, submit] = useSubmitOnce({
    mutationFn: (body: { on: boolean; user: string }) =>
      postJson<void>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${person.id}/watch`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: watchesKey(sheetId, user) }),
  });
  const taken = useRowAction(person.id, toggle.reset);

  return (
    <>
      <td data-testid="person-watched">{watched ? 'yes' : 'no'}</td>
      <td>
        <button
          type="button"
          data-testid="person-watch"
          disabled={toggle.isPending}
          onClick={() => {
            taken();
            submit({ on: !watched, user });
          }}
        >
          {watched ? 'Unwatch' : 'Watch'}
        </button>
        {toggle.isError && <span role="alert" data-testid="person-error"> The watch could not be changed.</span>}
      </td>
    </>
  );
}

export const contributions = [
  PersonColumns.fill({
    order: 60,
    Component: () => (
      <>
        <th>Watched</th>
        <th />
      </>
    ),
  }),
  PersonCells.fill({ order: 60, Component: PersonWatch }),
];
