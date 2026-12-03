import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useMovePerson, usePeople } from '../people/usePeople';
import { usePersonRowAction } from '../people/usePersonRowAction';

function MoveHead() {
  return <th>Move</th>;
}

/**
 * Up and down buttons that swap the person with the one above or below them in the list. The top
 * person cannot move up nor the bottom one down: the refusal shows the person's error, which the
 * next action on the row clears.
 */
function PersonMove({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const move = useMovePerson(sheetId, personId);
  const moveOnce = useSubmitOnce(move);
  const touchRow = usePersonRowAction(sheetId, personId, move.reset);
  const press = (direction: 'up' | 'down') => () => {
    touchRow();
    moveOnce(direction);
  };
  return (
    <td data-testid="person-moving">
      <button
        type="button"
        data-testid="person-move-up"
        disabled={move.isPending || person === undefined}
        onClick={press('up')}
      >
        ↑
      </button>{' '}
      <button
        type="button"
        data-testid="person-move-down"
        disabled={move.isPending || person === undefined}
        onClick={press('down')}
      >
        ↓
      </button>
      {move.isError && (
        <p role="alert" data-testid="person-error">
          {move.error instanceof HttpError && move.error.status === 409
            ? 'The top person cannot move up, nor the bottom one down.'
            : 'The person could not be moved.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 2, Component: MoveHead }),
  PersonRow.fill({ order: 2, Component: PersonMove }),
];
