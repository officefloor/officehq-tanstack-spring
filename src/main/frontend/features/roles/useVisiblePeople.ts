import type { Person } from '../people/usePeople';
import type { Crew } from '../crews/useCrews';
import { useCrews } from '../crews/useCrews';
import { useSheetToday } from '../sheet/useSheet';
import { isRestrictedOn, useDelegations, useRoles } from './useRoles';

/** A name as names are compared: trimmed, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/** The person on the sheet who has the user's name (by name, else by alias), if any. */
function personNamed(people: Person[], user: string): Person | undefined {
  const key = nameKey(user);
  if (!key) return undefined;
  return people.find((p) => nameKey(p.name) === key) ?? people.find((p) => (p.aliases ?? []).some((a) => nameKey(a) === key));
}

/**
 * The ids of the people a restricted user may see: the person with the user's name, and everyone
 * (lead and members) of each crew that person leads or belongs to. None when there is no such person.
 */
export function visibleIdsFor(people: Person[], crews: Crew[], user: string): Set<number> {
  const me = personNamed(people, user);
  const ids = new Set<number>();
  if (!me) return ids;
  ids.add(me.id);
  for (const c of crews) {
    if (c.lead.id === me.id || c.members.some((m) => m.id === me.id)) {
      ids.add(c.lead.id);
      c.members.forEach((m) => ids.add(m.id));
    }
  }
  return ids;
}

/**
 * Which people the user's people list may show: everyone, unless the user is restricted on the
 * sheet, when only {@link visibleIdsFor} them. Shows no one until the user's role is known, so a
 * restricted user never glimpses a row they may not see. Only the people list is narrowed: every
 * other figure stays over everyone on the sheet. `everyone` is the sheet's whole list, retired too,
 * so who the user is and who their crews hold is judged over all of it.
 */
export function usePeopleFilter(sheetId: string, user: string, everyone: Person[]): (people: Person[]) => Person[] {
  const roles = useRoles(sheetId);
  const delegations = useDelegations(sheetId);
  const crews = useCrews(sheetId);
  const today = useSheetToday(sheetId);
  if (roles.isPending || delegations.isPending) return () => [];
  if (!isRestrictedOn(roles.data ?? [], delegations.data ?? [], user, today)) return (people) => people;
  if (crews.isPending) return () => [];
  const ids = visibleIdsFor(everyone, crews.data ?? [], user);
  return (people) => people.filter((p) => ids.has(p.id));
}
