import { defineSlot } from '../Slot';
import type { Person } from '../../features/people/people';

/** Extra column headers of the people list, one `<th>` per contribution. */
export const PersonColumns = defineSlot<{ user: string; sheet: string }>('person.columns');

/** Extra cells of a person's row, one `<td>` per contribution, matching PersonColumns. */
export const PersonCells = defineSlot<{ user: string; sheet: string; person: Person }>('person.cells');

/** Tools shown on the people list above its rows (e.g. the quick-add bar). */
export const PeopleTools = defineSlot<{ user: string; sheet: string }>('people.tools');
