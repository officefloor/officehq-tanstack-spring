import { useState } from 'react';
import { PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SheetBody } from '../../slots/defs/sheetBody';
import { asFlag, asString, useSearchParam } from '../../url/useSearchParam';
import { PersonForm } from './PersonForm';
import { QuickAdd } from './QuickAdd';
import { ExportPeople } from './ExportPeople';
import { ExportTree } from './ExportTree';
import { useSheetToday } from '../sheet/useSheet';
import type { Person } from './usePeople';
import { gradeOn, nameWithGrade, useGrades, usePeople } from './usePeople';
import { useClaims } from '../claims/useClaims';
import { dueTotalOf } from '../claims/dueTotal';
import { useRates } from '../rates/useRates';
import { useFloor, useLate } from '../settings/useSettings';
import { useColumnShown } from '../columns/useColumns';
import { usePeopleFilter } from '../roles/useVisiblePeople';

/** How the list can be ordered on this screen. `added` is the list order itself. */
const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey =>
  SORT_KEYS.includes(raw as SortKey) ? (raw as SortKey) : 'added';

/** A name as names are compared: trimmed, ignoring case. */
const nameKey = (name: string) => name.trim().toLowerCase();

/**
 * The people in the order the screen shows them: by the chosen key, equal keys keeping list order
 * (the sort is stable). Only the screen's order: the list order itself is left as it is.
 */
function useSortedPeople(sheetId: string, people: Person[], sortBy: SortKey, today: string | undefined): Person[] {
  const claims = useClaims(sheetId).data ?? [];
  const rates = useRates(sheetId).data;
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const grades = useGrades(sheetId);
  if (sortBy === 'added') return people;
  let compare: (a: Person, b: Person) => number;
  if (sortBy === 'name') {
    compare = (a, b) => {
      const ka = nameKey(a.name), kb = nameKey(b.name);
      return ka < kb ? -1 : ka > kb ? 1 : 0;
    };
  } else if (sortBy === 'grade') {
    compare = (a, b) => grades.indexOf(gradeOn(a, today)) - grades.indexOf(gradeOn(b, today));
  } else {
    // Lowest due-total first; n/a last.
    const due = new Map(people.map((p) => [p.id, dueTotalOf(p, claims, rates, today, floor, charges, people)]));
    compare = (a, b) => {
      const da = due.get(a.id), db = due.get(b.id);
      if (da === undefined || db === undefined) return (da === undefined ? 1 : 0) - (db === undefined ? 1 : 0);
      return da < db ? -1 : da > db ? 1 : 0;
    };
  }
  return [...people].sort(compare);
}

/** The people on the sheet, in list order, with the form that adds or edits them. */
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const people = usePeople(sheetId);
  // Which columns this user's screen shows (a column switched off has no cell at all).
  const shown = useColumnShown(sheetId, user);
  // The grade shown is the one in force on the sheet's today.
  const today = useSheetToday(sheetId);
  // Which person's editor is open lives in the URL (`editPerson`).
  const [editId, setEditId] = useSearchParam('editPerson', asString);
  const editing = people.data?.find((p) => String(p.id) === editId);
  // Each press of Edit opens the editor afresh, with the person as last read from the store.
  const [opened, setOpened] = useState(0);
  // Why the last edit was refused: its editor closes and the add form shows the message.
  const [refusal, setRefusal] = useState<string | null>(null);
  // Retired people are left out of the list unless "show retired" is on. It lives in the URL
  // (`showRetired`), so loading a sheet leaves it as it is; it is off when the screen opens.
  const [showRetired, setShowRetired] = useSearchParam('showRetired', asFlag);
  // The order the list is shown in belongs to this user's screen only. It lives in the URL
  // (`sortPeople`), so loading a sheet leaves it as it is; it is "added" (list order) when the screen opens.
  const [sortBy, setSortBy] = useSearchParam('sortPeople', asSortKey);
  // A restricted user's list shows only the people of their crews and themselves.
  const visible = usePeopleFilter(sheetId, user, people.data ?? []);
  const shownPeople = useSortedPeople(sheetId, visible((people.data ?? []).filter((p) => showRetired || !p.retired)), sortBy, today);

  return (
    <section data-testid="people">
      <h2>People</h2>
      <PersonForm
        key={editing ? `edit-${editing.id}-${opened}` : 'add'}
        sheetId={sheetId}
        user={user}
        editing={editing}
        onDone={() => setEditId(undefined)}
        onRefused={(message) => {
          setEditId(undefined);
          setRefusal(message);
        }}
        refusal={editing ? null : refusal}
        onClearRefusal={() => setRefusal(null)}
      />
      <QuickAdd sheetId={sheetId} user={user} />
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
        <select
          data-testid="sort-by"
          value={sortBy}
          onChange={(e) => setSortBy(e.target.value === 'added' ? undefined : (e.target.value as SortKey))}
        >
          <option value="added">added</option>
          <option value="name">name</option>
          <option value="grade">grade</option>
          <option value="due-total">due-total</option>
        </select>
      </label>{' '}
      <ExportPeople sheetId={sheetId} />{' '}
      <ExportTree sheetId={sheetId} />
      {people.isError && <p role="alert" data-testid="people-error">The people could not be read.</p>}
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            {shown('terms') && <th>Terms</th>}
            {shown('contact') && <th>Contact</th>}
            <th>Tags</th>
            <th>From sheet</th>
            <th />
            <PersonColumns.Slot sheetId={sheetId} user={user} />
          </tr>
        </thead>
        <tbody>
          {shownPeople.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{nameWithGrade(p, today)}</td>
              <td data-testid="person-grade">{gradeOn(p, today)}</td>
              {shown('terms') && <td data-testid="person-terms">{p.terms ?? ''}</td>}
              {shown('contact') && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{(p.tags ?? []).join(', ')}</td>
              <td data-testid="person-origin">{p.originSheetId ?? ''}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => {
                    setOpened((n) => n + 1);
                    setRefusal(null);
                    setEditId(String(p.id));
                  }}>
                  Edit
                </button>
              </td>
              <PersonCells.Slot sheetId={sheetId} user={user} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 10, Component: People });
