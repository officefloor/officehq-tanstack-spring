import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { usePersonRowAction } from './rowAction';
import { peopleKey, usePeople, type Person } from './people';

function WatchedHead() {
  return <th>Watched</th>;
}

// Whether the signed-in user watches the person, and the toggle that starts or stops watching them. A watcher is
// told (in the audit file) when one of the person's claims is settled, approved or re-settled.
function PersonWatched({ sheet, personId }: { sheet: string; personId: number }) {
  const qc = useQueryClient();
  const people = usePeople(sheet);
  const person = people.data?.find((p) => p.id === personId);
  const once = useSubmitOnce();
  const watch = useMutation({
    mutationFn: (on: boolean) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheet)}/people/${personId}/watch`, { on }),
    onSuccess: async () => {
      await qc.invalidateQueries({ queryKey: peopleKey(sheet) });
    },
  });
  const rowActionTaken = usePersonRowAction(sheet, personId, watch.reset);
  const watched = person?.watched ?? false;

  return (
    <td>
      <span data-testid="person-watched">{watched ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={watch.isPending}
        onClick={() =>
          once(() => {
            watch.reset();
            rowActionTaken();
            return watch.mutateAsync(!watched);
          })
        }
      >
        {watched ? 'Unwatch' : 'Watch'}
      </button>
      {watch.isError && (
        <span data-testid="person-error" role="alert">
          {' '}This person could not be watched.
        </span>
      )}
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 36, Component: WatchedHead }),
  PersonCells.fill({ order: 36, Component: PersonWatched }),
];
