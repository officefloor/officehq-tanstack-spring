import { defineSlot } from '../Slot';

/**
 * The body of the home screen, shown once a sheet is loaded: the sheet's own content (people, …).
 * Each panel is its own feature file.
 */
export const HomeMain = defineSlot<{ sheetId: string }>('home.main');
