import { defineSlot } from '../Slot';

/**
 * The home page's body, for the active sheet: each panel on it (the people list, …) is its own
 * contribution — the page never lists them.
 */
export const HomeMain = defineSlot('home.main');
