import { defineSlot } from '../Slot';

/**
 * The body of the loaded sheet, under the sign-in and sheet bars on `/`. Every per-sheet feature
 * contributes its panel here; it is handed the active sheet id and the signed-in user.
 */
export const SheetBody = defineSlot<{ sheetId: string; user: string }>('sheet.body');
