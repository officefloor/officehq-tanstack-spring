import { cappedCents, personDueCents, shareMovesOf, useClaims } from '../claims/claims';
import { useRates } from '../rates/rates';
import { useCapCents, useFloorCents, useLateTerms } from '../settings/settings';
import { useSheetToday } from '../sheet/sheet';
import { liveClaims, usePeople } from './people';
import { personCutCents, usePools } from '../pools/pools';

/** Every person's due-total in hundredths (undefined: n/a), retired or not: at most the cap less their cut
 *  total (not below 0.00), the sum of their figures above it being their excess (also in hundredths). */
export function usePeopleDue(sheetId: string): { dueById: Map<number, bigint | undefined>; excessById: Map<number, bigint> } {
  const people = usePeople(sheetId);
  const claims = useClaims(sheetId);
  const rates = useRates(sheetId).data;
  const floor = useFloorCents(sheetId);
  const cap = useCapCents(sheetId);
  const today = useSheetToday();
  const lateTerms = useLateTerms(sheetId);
  const pools = usePools(sheetId).data ?? [];
  const dueById = new Map<number, bigint | undefined>();
  const excessById = new Map<number, bigint>();
  const moves = shareMovesOf(liveClaims(claims.data ?? [], people.data ?? [], today), people.data ?? [], rates, floor, lateTerms);
  for (const q of people.data ?? []) {
    const live = liveClaims((claims.data ?? []).filter((c) => c.personId === q.id), [q], today);
    const sum = personDueCents(live, rates, q.grades, today, floor, lateTerms, moves.get(q.id));
    const due = cappedCents(sum, cap, personCutCents(pools, q.id), live);
    dueById.set(q.id, due);
    excessById.set(q.id, sum === undefined || due === undefined ? 0n : sum - due);
  }
  return { dueById, excessById };
}
