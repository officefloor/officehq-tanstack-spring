import { defineSlot } from '../Slot';

/**
 * The shell's header bar, above the page: who is signed in and which sheet is active. Each control
 * is its own contribution — the shell never lists them.
 */
export const AppHeader = defineSlot('app.header');
