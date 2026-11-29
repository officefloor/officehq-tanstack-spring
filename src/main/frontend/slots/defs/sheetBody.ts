import { defineSlot } from '../Slot';

/**
 * The body of the open sheet: rendered once a sheet is loaded, with its id. Each feature kept
 * under a sheet (people, ...) contributes its own section here.
 */
export const SheetBody = defineSlot<{ sheet: string }>('sheet.body');
