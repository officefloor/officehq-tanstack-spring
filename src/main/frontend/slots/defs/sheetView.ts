import { defineSlot } from '../Slot';

/**
 * The active sheet's content. Every per-sheet feature (people, claims, ...) contributes its panel
 * here; it is rendered only once a user is signed in and a sheet is loaded.
 */
export const SheetView = defineSlot<{ sheetId: string }>('sheet.view');
