import { defineSlot } from '../Slot';
import type { Person } from '../../features/people/people';

/** Extra header cells of the people list, one per column a feature adds. */
export const PersonColumnHeads = defineSlot('person.columnHeads');

/** Extra cells on a person's row, matching PersonColumnHeads in order. */
export const PersonColumns = defineSlot<{ person: Person }>('person.columns');

/** What is shown under a person's row, inside it (their claims, …). */
export const PersonDetail = defineSlot<{ person: Person }>('person.detail');
