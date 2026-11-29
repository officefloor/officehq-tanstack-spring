import { useColumnShown } from '../columns/columns';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';
import { useSortedPeople } from './sort';
import { EDITING_PARAM, announceEditOpened, SHOW_RETIRED_PARAM, isRetired, shownName, usePeople, type Person } from './people';
import { useCrews } from '../crews/crews';
import { useMyRole } from '../settings/settings';
import { useSession } from '../session/session';

/** Which people the signed-in user may see on the list: everyone, unless their role is restricted — then only the
 *  person with their name and the people of the crews that person leads or belongs to. Nobody until the role (and,
 *  for a restricted user, the crews) is known, so no other row ever shows. */
function useVisible(sheet: string, people: Person[]): (p: Person) => boolean {
  const user = useSession().data?.user ?? null;
  const role = useMyRole(sheet);
  const crews = useCrews(sheet);
  if (!role.data) return () => false;
  if (role.data.role !== 'restricted') return () => true;
  if (!crews.data) return () => false;
  const shown = new Set(people.filter((p) => user !== null && p.name === user).map((p) => p.id));
  for (const c of crews.data) {
    const ids = [...(c.lead ? [c.lead.id] : []), ...c.members.map((m) => m.id)];
    if (ids.some((id) => people.some((p) => p.id === id && p.name === user))) ids.forEach((id) => shown.add(id));
  }
  return (p) => shown.has(p.id);
}

// Every person on the sheet (retired people only while "show retired" is on), in the screen's sort (list order, their positions, by default), with their name and grade; other
// features add columns to it (slots/defs/personRow.ts).
function PeopleList({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const showTerms = useColumnShown('terms');
  const showContact = useColumnShown('contact');
  const [, setEditing] = useSearchParam(EDITING_PARAM, asString);
  const [showRetired] = useSearchParam(SHOW_RETIRED_PARAM, asFlag);
  // shown in the screen's sort; the list order itself is unchanged
  // a restricted user sees only their own crews' people; every other figure is still over everyone
  const visible = useVisible(sheet, people.data ?? []);
  const listed = useSortedPeople(sheet, (people.data ?? []).filter((p) => (showRetired || !isRetired(p)) && visible(p)));

  return (
    <table data-testid="people">
      <thead>
        <tr>
          <th>Name</th>
          <th>Grade</th>
          {showTerms && <th>Terms</th>}
          {showContact && <th>Contact</th>}
          <th>Tags</th>
          <th>From sheet</th>
          <PeopleHead.Slot sheet={sheet} />
          <th />
        </tr>
      </thead>
      <tbody>
        {listed.map((p) => (
          <tr key={p.id} data-testid={`person-row-${p.id}`}>
            <td data-testid="person-name">{shownName(p)}</td>
            <td data-testid="person-grade">{p.grade}</td>
            {showTerms && <td data-testid="person-terms">{p.terms ?? ''}</td>}
            {showContact && <td data-testid="person-contact">{p.contact ?? ''}</td>}
            <td data-testid="person-tags">{(p.tags ?? []).join(', ')}</td>
            <td data-testid="person-origin">{p.origin ?? ''}</td>
            <PersonCells.Slot sheet={sheet} personId={p.id} />
            <td>
              <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                  setEditing(String(p.id));
                  announceEditOpened(p.id);
                }}>
                Edit
              </button>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}

export const contribution = HomePage.fill({ order: 20, Component: PeopleList });
