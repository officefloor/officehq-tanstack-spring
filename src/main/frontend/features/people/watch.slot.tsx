import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { usePeople, useToggleWatch } from './people';
import { useCurrentUser } from '../session/session';
import { Fig } from '../locale/Fig';

/** Whether the signed-in user watches the person, and the button that toggles it. */
function PersonWatch({ sheet, personId }: { sheet: string; personId: number }) {
  const [user] = useCurrentUser();
  const people = usePeople(sheet);
  const watch = useToggleWatch(sheet, personId);
  const person = people.data?.find((p) => p.id === personId);
  const watched = (person?.watchers ?? []).includes(user.trim());
  const acted = useRowAction(personId, () => watch.reset());
  return (
    <td>
      Watched <span data-testid="person-watched"><Fig>{watched ? 'yes' : 'no'}</Fig></span>{' '}
      <button
        type="button"
        data-testid="person-watch"
        disabled={watch.isPending || !person}
        onClick={() => {
          acted();
          watch.mutate();
        }}
      >
        {watched ? 'Unwatch' : 'Watch'}
      </button>
      {watch.isError && <p data-testid="person-error">Could not change the watch.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 47, Component: PersonWatch });
