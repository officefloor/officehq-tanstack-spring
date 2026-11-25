import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { useClaims } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { useSheetToday } from '../sheet/useSheet';
import { isActive } from './active';

/** Whether the person is active (yes/no): see {@link isActive}. */
function PersonActive({ sheetId, person }: { sheetId: string; person: Person }) {
  const claims = useClaims(sheetId).data ?? [];
  const today = useSheetToday(sheetId);
  return <td data-testid="person-active">{isActive(person, claims, today) ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonColumns.fill({ order: 17, Component: () => <th>Active</th> }),
  PersonCells.fill({ order: 17, Component: PersonActive }),
];
