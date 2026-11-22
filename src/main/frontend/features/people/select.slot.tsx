import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import type { Person } from './people';
import { setPersonSelected, useSelectedPeople } from './selection';

/** The checkbox that selects a person for a bulk action. */
function SelectCell({ person }: { user: string; sheet: string; person: Person }) {
  const selected = useSelectedPeople();
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label={`Select ${person.name}`}
        checked={selected.has(person.id)}
        onChange={(e) => setPersonSelected(person.id, e.target.checked)}
      />
    </td>
  );
}

export const contributions = [
  PersonColumns.fill({ order: 1, Component: () => <th>Select</th> }),
  PersonCells.fill({ order: 1, Component: SelectCell }),
];
