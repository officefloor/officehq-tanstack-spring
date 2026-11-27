import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { heldIds, isActive, useClaims } from '../claims/claims';
import { useSheetToday } from '../sheet/sheet';
import { usePeople } from './people';
import type { Person } from './people';

// Active: on a person's row whether they have an OPEN (or PENDING) claim that counts dated within the
// 30 days up to and including the sheet's today.

function ActiveHead() {
  return <th>Active</th>;
}

function PersonActive({ person }: { person: Person }) {
  const claims = useClaims();
  const people = usePeople();
  const today = useSheetToday();
  const active = isActive(person.id, claims.data ?? [], heldIds(people.data ?? []), today);
  return <td data-testid="person-active">{active ? 'yes' : 'no'}</td>;
}

export const contributions = [
  PersonColumnHeads.fill({ order: 37, Component: ActiveHead }),
  PersonColumns.fill({ order: 37, Component: PersonActive }),
];
