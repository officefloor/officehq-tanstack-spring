import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { useClaims } from '../claims/claims';
import type { Person } from '../people/people';
import { useSheetToday } from '../sheet/sheetToday';
import { isActive } from './active';

function ActiveHead() {
  return <th>Active</th>;
}

/** Whether the person is active: an open claim that counts, dated within the last 30 days. */
function PersonActive({ sheetId, user, person }: { sheetId: string; user: string; person: Person }) {
  const claims = useClaims(sheetId).data;
  const today = useSheetToday(sheetId, user);
  return (
    <td>
      active{' '}
      <span data-testid="person-active">{claims && today ? (isActive(person, claims, today) ? 'yes' : 'no') : ''}</span>
    </td>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 33, Component: ActiveHead }),
  PersonRow.fill({ order: 33, Component: PersonActive }),
];
