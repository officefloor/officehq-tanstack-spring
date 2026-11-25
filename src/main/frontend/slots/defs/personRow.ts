import { defineSlot } from '../Slot';
import type { Person } from '../../features/people/usePeople';

/** Extra columns of the people table: a header cell each, and the matching cell in every row. */
export const PersonColumns = defineSlot<{ sheetId: string; user: string }>('person.columns');

/** A person row's extra cells (one per PersonColumns contribution, in the same order). */
export const PersonCells = defineSlot<{ sheetId: string; user: string; person: Person }>('person.cells');
