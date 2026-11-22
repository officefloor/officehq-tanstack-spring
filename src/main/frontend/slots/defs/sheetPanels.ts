import { defineSlot } from '../Slot';

/**
 * The body of the home screen once a user is signed in and a sheet is loaded. Every per-sheet
 * feature (people, claims, ...) contributes its panel here; it is handed the signed-in user and
 * the active sheet id.
 */
export const SheetPanels = defineSlot<{ user: string; sheet: string }>('sheet.panels');
