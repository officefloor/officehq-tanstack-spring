import { defineSlot } from '../Slot';

/**
 * The people table's extra columns. A feature that shows something per person contributes its
 * header cell to PersonHead and its cell (a <td>) to PersonRow, at the same `order`.
 */
export const PersonHead = defineSlot<{ sheetId: string }>('people.head');
export const PersonRow = defineSlot<{ sheetId: string; personId: number }>('people.row');
