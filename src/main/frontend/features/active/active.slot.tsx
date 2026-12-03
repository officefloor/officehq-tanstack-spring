import { countsLive, heldIdsOf, isOpen, useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { useSheetToday } from '../sheet/useSheet';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';

/** How many days back from the sheet's today (today included) a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/** The date (yyyy-mm-dd) `days` days before `day` (yyyy-mm-dd). */
function daysBefore(day: string, days: number): string {
  const d = new Date(`${day}T00:00:00Z`);
  d.setUTCDate(d.getUTCDate() - days);
  return d.toISOString().slice(0, 10);
}

/**
 * Whether each person is active: they have an OPEN or PENDING claim that counts (live: not
 * deferred, not of a person whose retirement is reached while unbound) dated within the 30 days up to and
 * including the sheet's today.
 */
export function useIsActive(sheetId: string): (personId: number) => boolean {
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const heldIds = heldIdsOf(people);
  const from = today ? daysBefore(today, ACTIVE_DAYS - 1) : '';
  return (personId) =>
    today !== '' &&
    claims.some(
      (c) => c.personId === personId && isOpen(c) && countsLive(c, heldIds) && from <= c.date && c.date <= today,
    );
}

function ActiveHead() {
  return <th>Active</th>;
}

/** The person's active flag: yes or no. */
function PersonActive({ sheetId, personId }: { sheetId: string; personId: number }) {
  const active = useIsActive(sheetId)(personId);
  return (
    <td>
      <span data-testid="person-active">{active ? 'yes' : 'no'}</span>
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 18, Component: ActiveHead }),
  PersonRow.fill({ order: 18, Component: PersonActive }),
];
