import { defineSlot } from '../Slot';

/**
 * The home page's body, for the active sheet: each panel (the people form, the people list, ...)
 * is its own contribution under features/. Rendered only once a sheet is loaded.
 */
export const HomePage = defineSlot<{ sheet: string }>('home.page');
