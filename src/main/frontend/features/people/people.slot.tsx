import { useRef, useState, type FormEvent } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { SheetView } from '../../slots/defs/sheetView';
import { useMyRole } from '../access/useAccess';
import { ColumnChooser } from '../columns/ColumnChooser';
import { useCrews } from '../crews/useCrews';
import { useColumnShown } from '../columns/useColumns';
import { useShowRetired } from '../retire/useShowRetired';
import { QuickAddBar } from './QuickAddBar';
import { SORT_KEYS, usePeopleSort, useSortedPeople, type SortKey } from './usePeopleSort';
import { freshPerson, isStale, usePeople, useSavePerson, type Grade, type Person } from './usePeople';
import { useGradeCodes } from '../grades/useGrades';

/**
 * The people on the sheet: a form to add one or edit one, and the list in list order (by position). Retired
 * people have no row unless "show retired" is on. A restricted user sees only themselves (the person with
 * their name) and the people of the crews they lead or belong to; every other figure is still over everyone.
 */
function People({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId);
  const [showRetired, setShowRetired] = useShowRetired();
  const visible = useVisiblePeople(sheetId, people.data);
  const listed = (people.data ?? []).filter((p) => (showRetired || !p.retired) && visible(p));
  const [sort, setSort] = usePeopleSort();
  const shown = useSortedPeople(sheetId, listed);
  const save = useSavePerson(sheetId);
  const showTerms = useColumnShown(sheetId, 'terms');
  const showContact = useColumnShown(sheetId, 'contact');
  const submitOnce = useSubmitOnce(save);
  const [editId, setEditId] = useState<number | null>(null);
  // the version of the person the editor loaded: the save is refused if it is no longer current
  const [version, setVersion] = useState<number | null>(null);
  // the person being edited as of now, for an answer that arrives after the editor has moved on
  const editing = useRef<number | null>(null);
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');
  const GRADES = useGradeCodes(sheetId);
  // the date the form's grade applies from (blank: the sheet's today)
  const [gradeFrom, setGradeFrom] = useState('');
  // the person's own terms in days (blank: none)
  const [terms, setTerms] = useState('');
  // the date the form's terms apply from (blank: the beginning of time)
  const [termsFrom, setTermsFrom] = useState('');
  // the person's contact (blank: none)
  const [contact, setContact] = useState('');
  // the person's tags, comma separated (blank: none)
  const [tags, setTags] = useState('');

  const resetForm = () => {
    editing.current = null;
    setEditId(null);
    setVersion(null);
    setName('');
    setGrade('A');
    setGradeFrom('');
    setTerms('');
    setTermsFrom('');
    setContact('');
    setTags('');
  };

  const openEditor = (p: Person) => {
    save.reset();
    editing.current = p.id;
    setEditId(p.id);
    setVersion(p.version);
    setName(p.name);
    setGrade(p.grade);
    setGradeFrom('');
    setTerms(p.ownTerms === null ? '' : String(p.ownTerms));
    setTermsFrom('');
    setContact(p.contact ?? '');
    setTags((p.tags ?? []).join(', '));
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    // an empty name (400) or a name already on the sheet (409) is refused by the server: the form
    // keeps its values and shows its error. A save of a person someone else has saved since the
    // editor loaded it (412) is refused too: the form then shows the person as now stored. Any
    // other refused edit closes the editor, its error still shown.
    const id = editId;
    submitOnce(
      { id, version, input: { name, grade, gradeFrom, terms, termsFrom, contact, tags } },
      {
        onSuccess: resetForm,
        onError: async (error) => {
          if (id === null) return;
          // an edit refused for its values closes the editor (its error stays shown): the form is
          // ready to add again; only a stale edit is re-opened on the person as now stored
          if (!isStale(error)) {
            if (editing.current === id) resetForm();
            return;
          }
          const current = await freshPerson(sheetId, id).catch(() => undefined);
          if (!current || editing.current !== id) return;
          setVersion(current.version);
          setName(current.name);
          setGrade(current.grade);
          setTerms(current.ownTerms === null ? '' : String(current.ownTerms));
          setTermsFrom('');
          setContact(current.contact ?? '');
          setTags((current.tags ?? []).join(', '));
        },
      },
    );
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form data-testid="person-form" onSubmit={submit}>
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Grade{' '}
          <select
            data-testid="person-form-grade"
            value={grade}
            onChange={(e) => {
              setGrade(e.target.value as Grade);
              save.reset();
            }}
          >
            {GRADES.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          From{' '}
          <input
            data-testid="person-form-grade-from"
            placeholder="yyyy-mm-dd"
            value={gradeFrom}
            onChange={(e) => {
              setGradeFrom(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Terms (business days){' '}
          <input
            data-testid="person-form-terms"
            placeholder="none"
            value={terms}
            onChange={(e) => {
              setTerms(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Terms from{' '}
          <input
            data-testid="person-form-terms-from"
            placeholder="yyyy-mm-dd"
            value={termsFrom}
            onChange={(e) => {
              setTermsFrom(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Contact{' '}
          <input
            data-testid="person-form-contact"
            placeholder="none"
            value={contact}
            onChange={(e) => {
              setContact(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <label>
          Tags{' '}
          <input
            data-testid="person-form-tags"
            placeholder="comma separated"
            value={tags}
            onChange={(e) => {
              setTags(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editId === null ? 'Add' : 'Save'}
        </button>
        {editId !== null && (
          <>
            {' '}
            <button
              type="button"
              data-testid="person-form-cancel"
              onClick={() => {
                save.reset();
                resetForm();
              }}
            >
              Cancel
            </button>
          </>
        )}
        {save.isError && (
          <p role="alert" data-testid="person-form-error">
            {isStale(save.error)
              ? 'Someone else saved this person after you opened it: the form now shows their values.'
              : save.error instanceof HttpError && save.error.status === 409
                ? 'That name or contact is already in use on this sheet or another sheet of its tree (as a name or an alias), or this person clashes and must be renamed.'
                : 'Enter a name, a grade (A, B or C), a from-date (yyyy-mm-dd) or none, and terms (whole days) or none with a from-date (yyyy-mm-dd) or none.'}
          </p>
        )}
      </form>
      <QuickAddBar sheetId={sheetId} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked || undefined)}
        />{' '}
        Show retired
      </label>{' '}
      <label>
        Sort by{' '}
        <select
          data-testid="sort-by"
          value={sort}
          onChange={(e) => setSort(e.target.value === 'added' ? undefined : (e.target.value as SortKey))}
        >
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>
      <ColumnChooser sheetId={sheetId} />
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            {showTerms && <th>Terms</th>}
            {showContact && <th>Contact</th>}
            <th>Tags</th>
            <th>From sheet</th>
            <th />
            <PersonHead.Slot sheetId={sheetId} />
          </tr>
        </thead>
        <tbody>
          {shown.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>{`${p.name} (${p.grade})`}</td>
              <td data-testid="person-grade">{p.grade}</td>
              {showTerms && <td data-testid="person-terms">{p.terms ?? ''}</td>}
              {showContact && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{(p.tags ?? []).join(', ')}</td>
              <td data-testid="person-origin">{p.origin ?? ''}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonRow.Slot sheetId={sheetId} personId={p.id} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

/**
 * Which people the signed-in user may see a row for: everyone, unless they act as a restricted user;
 * then only the person with their name and the leads and members of the crews that person leads or
 * belongs to (nobody when no person has their name). Nobody while the role is still loading.
 */
function useVisiblePeople(sheetId: string, people: Person[] | undefined): (p: Person) => boolean {
  const role = useMyRole(sheetId);
  const crews = useCrews(sheetId);
  if (role.data === undefined) return () => false;
  if (role.data.role !== 'restricted') return () => true;
  const me = (people ?? []).find((p) => p.me);
  if (me === undefined) return () => false;
  const ids = new Set<number>([me.id]);
  for (const c of crews.data ?? []) {
    const people = [...(c.lead ? [c.lead] : []), ...c.members];
    if (people.some((m) => m.id === me.id)) people.forEach((m) => ids.add(m.id));
  }
  return (p) => ids.has(p.id);
}

export const contribution = SheetView.fill({ order: 10, Component: People });
