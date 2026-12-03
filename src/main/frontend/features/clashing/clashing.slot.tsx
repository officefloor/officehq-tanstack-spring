import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople } from '../people/usePeople';

function ClashingHead() {
  return <th>Clashing</th>;
}

/** Whether the person's name or an alias is already used on another sheet of the sheet's tree. */
function PersonClashing({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  return (
    <td>
      <span data-testid="person-clashing">{person?.clashing ? 'yes' : 'no'}</span>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 13, Component: ClashingHead }),
  PersonRow.fill({ order: 13, Component: PersonClashing }),
];
