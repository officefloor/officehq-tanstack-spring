import { defineSlot } from '../Slot';
import type { PersonView } from '../../features/people/usePeople';

/**
 * The columns of the people list. A feature that shows something per person contributes a header
 * cell to PersonHead and a <td> to PersonCells (rendered inside the person's row, so anything a
 * test reads for that person sits under `person-row-<id>`). Use the same `order` in both.
 */
export const PersonHead = defineSlot<{ sheetId: string; user: string }>('person.head');
export const PersonCells = defineSlot<{ sheetId: string; user: string; person: PersonView }>('person.cells');
