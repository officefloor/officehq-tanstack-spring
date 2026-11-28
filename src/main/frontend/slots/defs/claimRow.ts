import { defineSlot } from '../Slot';

/** Extra cells of a claim's row (inline elements, each carrying its own data-testid), after its date. */
export const ClaimCells = defineSlot<{ sheet: string; claimId: number; date: string; dueBy: string }>('claim.cells');
