import { defineSlot } from '../Slot';
import type { Claim } from '../../features/claims/claims';
import type { Person } from '../../features/people/people';

/**
 * One claim in a person's claim list. A feature adds a value to every claim by filling this
 * region; it is rendered inside the claim's row (`claim-row-<id>`), so everything a contribution
 * renders there belongs to that claim.
 */
export const ClaimRow = defineSlot<{ sheetId: string; user: string; person: Person; claim: Claim }>('claims.row');
