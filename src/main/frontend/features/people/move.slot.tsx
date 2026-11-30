import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useMovePerson } from './people';

/** The buttons that swap the person with the one above or below them in the list. The top person
 *  cannot move up nor the bottom one down: the server refuses it, and the row shows the error. */
function PersonMove({ sheet, personId }: { sheet: string; personId: number }) {
  const move = useMovePerson(sheet, personId);
  const acted = useRowAction(personId, () => move.reset());
  const press = (direction: 'up' | 'down') => {
    acted();
    move.mutate(direction);
  };
  return (
    <td>
      <button type="button" data-testid="person-move-up" disabled={move.isPending} onClick={() => press('up')}>
        Up
      </button>{' '}
      <button type="button" data-testid="person-move-down" disabled={move.isPending} onClick={() => press('down')}>
        Down
      </button>
      {move.isError && <p data-testid="person-error">Could not move the person there.</p>}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 5, Component: PersonMove });
