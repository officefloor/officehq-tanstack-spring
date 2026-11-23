import { defineSlot } from '../Slot';
import type { Person } from '../../features/people/people';

/**
 * The people table. A feature adds a column by filling both regions: a header cell (`<th>`) in
 * PeopleHead, and a cell (`<td>`) in PersonRow, which is rendered inside each person's row
 * (`person-row-<id>`), so everything a contribution renders there belongs to that person.
 */
export const PeopleHead = defineSlot<{ sheetId: string; user: string }>('people.head');
export const PersonRow = defineSlot<{ sheetId: string; user: string; person: Person }>('people.row');
