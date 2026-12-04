import { defineSlot } from '../Slot';
import type { Person } from '../../features/people/peopleQuery';

/**
 * Extra columns of the people table. A feature adds a column by filling both regions: its header
 * cell (`<th>`) in PersonColumnHeads and its cell (`<td>`) for each person in PersonColumnCells.
 */
export const PersonColumnHeads = defineSlot('people.column.heads');

export const PersonColumnCells = defineSlot<{ person: Person; sheetId: string; user: string }>(
  'people.column.cells',
);
