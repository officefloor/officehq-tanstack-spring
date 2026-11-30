import { PersonRow } from '../../slots/defs/personRow';
import { selectPerson, useSelectedPeople } from './selection';

/** The checkbox that ticks a person for a bulk action. */
function PersonSelect({ sheet, personId }: { sheet: string; personId: number }) {
  const selected = useSelectedPeople(sheet).has(personId);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label="Select"
        checked={selected}
        onChange={(e) => selectPerson(sheet, personId, e.target.checked)}
      />
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 0, Component: PersonSelect });
