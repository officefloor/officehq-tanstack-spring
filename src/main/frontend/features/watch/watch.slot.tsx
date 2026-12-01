import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople, useWatchPerson } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';

function WatchHead() {
  return <th>Watched</th>;
}

/**
 * Whether the signed-in user watches the person, and the toggle that starts or stops watching.
 * A refused toggle shows the person's error, which the next action on the row clears.
 */
function PersonWatch({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const watch = useWatchPerson(sheetId, personId);
  const watchOnce = useSubmitOnce(watch);
  const touchRow = usePersonRowAction(sheetId, personId, watch.reset);
  const watched = person?.watched ?? false;
  return (
    <td data-testid="person-watching">
      <span data-testid="person-watched">{watched ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={watch.isPending || person === undefined}
        onClick={() => {
          touchRow();
          watchOnce(!watched);
        }}
      >
        {watched ? 'Unwatch' : 'Watch'}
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
  PersonHead.fill({ order: 50, Component: WatchHead }),
  PersonRow.fill({ order: 50, Component: PersonWatch }),
];
