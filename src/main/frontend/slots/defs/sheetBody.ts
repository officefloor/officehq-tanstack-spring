import { defineSlot } from '../Slot';

/**
 * The body of the active sheet. Every per-sheet feature fills it; it is rendered only once a user
 * is signed in and a sheet is loaded.
 */
export const SheetBody = defineSlot<{ sheetId: string; user: string }>('sheet.body');
