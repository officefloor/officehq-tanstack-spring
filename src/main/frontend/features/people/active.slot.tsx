import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { holdsOf, type PersonView } from './usePeople';
import { counts, isOpen, useClaims, type ClaimView } from '../claims/useClaims';
import { addDays } from '../rates/useRates';
import { useSheetToday } from '../sheet/useSheet';

/** How many days, up to and including the sheet's today, a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/**
 * Whether the person is active: they have an open (OPEN or PENDING) claim that counts (see `counts`)
 * dated within the ACTIVE_DAYS days up to and including `today` ('' while the sheet loads: no one is).
 */
export function isActive(person: PersonView, mine: ClaimView[], today: string): boolean {
  if (!today) return false;
  const from = addDays(today, -(ACTIVE_DAYS - 1));
  const holds = holdsOf([person]);
  return mine.some((c) => isOpen(c) && counts(c, holds) && from <= c.date && c.date <= today);
}

function ActiveHead() {
  return <th>Active</th>;
}

function PersonActive({ sheetId, person }: { sheetId: string; user: string; person: PersonView }) {
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  const active = isActive(person, claims.filter((c) => c.personId === person.id), today);
  return <td data-testid="person-active">{active ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonHead.fill({ order: 35, Component: ActiveHead }),
  PersonCells.fill({ order: 35, Component: PersonActive }),
];
