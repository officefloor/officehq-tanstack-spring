import { defineSlot } from '../Slot';

/**
 * Extra cells on a person's row in the people list. Each feature kept per person (claims, ...)
 * contributes its own <td> here.
 */
export const PersonRow = defineSlot<{ sheet: string; personId: number }>('person.row');
