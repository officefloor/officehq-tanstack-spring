import { defineSlot } from '../Slot';

/** Extra column headers of the people table, one `<th>` per contribution. */
export const PeopleHead = defineSlot<{ sheet: string }>('people.head');

/** Extra cells of a person's row, one `<td>` per contribution, in the same order as PeopleHead. */
export const PersonCells = defineSlot<{ sheet: string; personId: number }>('person.cells');
