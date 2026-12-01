import { useState } from 'react';
import { useColumnShown } from './columns';
import { ColumnChooser } from './ColumnChooser';
import { PersonRow } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { type Person, nameWithGrade, personNamed, useEditingPerson, usePeople, useShowRetired } from './people';
import { PersonForm } from './PersonForm';
import { QuickAdd } from './QuickAdd';

import { type Late, personDueOf, useClaims } from '../claims/claims';
import { useRates } from '../rates/rates';
import { useMyRole, useSettings } from '../access/access';
import { useCrews } from '../crews/crews';
import { useCurrentUser } from '../session/session';
import { useSheetToday } from '../session/session';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { Fig } from '../locale/Fig';
import { useCutTotals } from '../pools/pools';

/** The keys the people list can be sorted by on this user's screen; `added` is list order. */
const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey => {
  const s = asString(raw);
  return (SORT_KEYS as readonly string[]).includes(s) ? (s as SortKey) : 'added';
};

/** How the people list is sorted on this screen: added (list order) when the screen is first
 *  opened; loading a sheet leaves it as it is. Only what the screen shows changes. */
const useSortBy = () => useSearchParam('sortBy', asSortKey);

/** The key a name is compared by: trimmed and lower-cased (as the server compares names). */
const nameKey = (name: string) => name.trim().toLowerCase();
const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

/** The people sorted by the key; equal keys keep list order (the sort is stable). Due-total puts
 *  n/a last, as the rows show it. */
function useSorted(sheet: string, listed: Person[] | undefined, all: Person[] | undefined, key: SortKey) {
  const claims = useClaims(sheet);
  const rates = useRates(sheet);
  const settings = useSettings(sheet);
  const today = useSheetToday();
  const cuts = useCutTotals(sheet);
  if (!listed || key === 'added') return listed;
  if (key === 'name') return [...listed].sort((a, b) => cmp(nameKey(a.name), nameKey(b.name)));
  if (key === 'grade') return [...listed].sort((a, b) => cmp(a.grade, b.grade));
  if (!claims.data || !settings.data || !all) return listed;
  const s = settings.data;
  const lateOn: Late = { terms: s.terms, today, pct: s.latePct, policy: s.policyDate, cap: s.cap, caps: s.caps, cuts };
  const due = new Map(listed.map((p) => [p.id, personDueOf(p, claims.data!, all, rates.data, s.floor, lateOn)]));
  return [...listed].sort((a, b) => {
    const x = due.get(a.id);
    const y = due.get(b.id);
    if (x === undefined || y === undefined) return x === y ? 0 : x === undefined ? 1 : -1;
    return x < y ? -1 : x > y ? 1 : 0;
  });
}

/** Which people the signed-in user may see on the list: everyone, unless the user is restricted —
 *  then only the person with the user's name and the leads and members of the crews that person
 *  leads or belongs to (no one when there is no such person). Undefined until the user's role (and,
 *  for a restricted user, the crews) has arrived, so no row shows that should not. */
function useVisible(sheet: string, people: Person[] | undefined): ((p: Person) => boolean) | undefined {
  const [user] = useCurrentUser();
  const role = useMyRole(sheet);
  const crews = useCrews(sheet);
  if (user === '') return () => true;
  if (role.isError) return () => true;
  if (!role.data) return undefined;
  if (role.data.role !== 'restricted') return () => true;
  if (!people || !crews.data) return undefined;
  const me = personNamed(people, user);
  if (!me) return () => false;
  const ids = new Set<number>([me.id]);
  for (const c of crews.data) {
    if (c.leadId === me.id || c.members.some((m) => m.personId === me.id)) {
      if (c.leadId != null) ids.add(c.leadId);
      c.members.forEach((m) => ids.add(m.personId));
    }
  }
  return (p) => ids.has(p.id);
}

/** The sheet's people, in list order, with the form to add or edit one. */
function People({ sheet }: { sheet: string }) {
  const people = usePeople(sheet);
  const [editingId, setEditing] = useEditingPerson();
  const editing = people.data?.find((p) => String(p.id) === editingId);
  // Counts each press of an edit button, so opening the editor again re-loads the person even
  // when the same person's editor is already open.
  const [opened, setOpened] = useState(0);
  const [showRetired, setShowRetired] = useShowRetired();
  // why the last editor's save was refused: the editor closes back to adding, still showing it
  const [refusal, setRefusal] = useState<string>();
  // a retired person has no row at all unless "show retired" is on
  const [sortBy, setSortBy] = useSortBy();
  const shown = useColumnShown();
  const visible = useVisible(sheet, people.data);
  const listed = useSorted(sheet, visible && people.data?.filter((p) => visible(p) && (showRetired || !p.retired)),
    people.data, sortBy);
  return (
    <section data-testid="people">
      <h2>People</h2>
      {/* keyed so opening an editor (or closing it) re-fills the form from that person */}
      <PersonForm key={editing ? `edit-${editing.id}-${opened}` : 'add'} sheet={sheet} editing={editing}
        refusal={editing ? undefined : refusal} onRefused={setRefusal} />
      <QuickAdd sheet={sheet} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked ? true : undefined)}
        />{' '}
        Show retired
      </label>{' '}
      <label>
        Sort by{' '}
        <select data-testid="sort-by" value={sortBy}
          onChange={(e) => setSortBy(e.target.value === 'added' ? undefined : (e.target.value as SortKey))}>
          {SORT_KEYS.map((k) => <option key={k} value={k}>{k}</option>)}
        </select>
      </label>
      <ColumnChooser />
      {people.isError && <p data-testid="people-error">Could not load the people.</p>}
      <table data-testid="people-list">
        <tbody>
          {listed?.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{nameWithGrade(p.name, p.grade)}</td>
              <td data-testid="person-grade">{p.grade}</td>
              {shown('terms') && <td data-testid="person-terms"><Fig>{p.terms ?? ''}</Fig></td>}
              {shown('contact') && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{(p.tags ?? []).join(', ')}</td>
              <td>From <span data-testid="person-origin">{p.origin ?? ''}</span></td>
              <td>Clashing <span data-testid="person-clashing"><Fig>{p.clashing ? 'yes' : 'no'}</Fig></span></td>
              <PersonRow.Slot sheet={sheet} personId={p.id} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                    setOpened((n) => n + 1);
                    setRefusal(undefined);
                    setEditing(String(p.id));
                  }}>
                  Edit
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 10, Component: People });
