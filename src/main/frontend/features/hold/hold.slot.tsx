import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { useHoldPerson, usePeople } from '../people/usePeople';

function HoldHead() {
  return <th>Hold</th>;
}

/**
 * Whether the person is on hold, and the button that puts them on hold or takes them off it. A
 * refused press shows the person's error, which the next press clears.
 */
function PersonHold({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  const hold = useHoldPerson(sheetId, personId);
  const holdOnce = useSubmitOnce(hold);
  const held = person?.held ?? false;
  return (
    <td data-testid="person-holding">
      <span data-testid="person-hold">{held ? 'yes' : 'no'}</span>{' '}
      <button
        type="button"
        data-testid="person-hold-toggle"
        disabled={hold.isPending || person === undefined}
        onClick={() => holdOnce(!held)}
      >
        {held ? 'Release' : 'Hold'}
      </button>
      {hold.isError && (
        <p role="alert" data-testid="person-error">
          {held ? 'The person could not be released.' : 'The person could not be put on hold.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 45, Component: HoldHead }),
  PersonRow.fill({ order: 45, Component: PersonHold }),
];
