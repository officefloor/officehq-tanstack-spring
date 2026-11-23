import { defineSlot } from '../Slot';

/**
 * The body of the home screen once a user is signed in and a sheet is loaded. Every per-sheet
 * feature contributes its panel here; the context is the active sheet and the signed-in user.
 */
export const SheetMain = defineSlot<{ sheetId: string; user: string }>('sheet.main');
