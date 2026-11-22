import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { PeopleTools, PersonCells, PersonColumns } from '../../slots/defs/personRow';
import { SORT_KEYS, nameWithGrade, noteAddedHere, useAddedHere, peopleKey, peoplePath, sortPeople, useEditingPerson, usePeople, usePeopleSort, useShowRetired } from './people';
import { useSheetGrades } from '../grades/grades';
import type { Grade, Person } from './people';
import { dueKey, useDues } from '../due/due';
import { useColumnShown } from '../columns/columns';
import { useVisiblePeople } from '../crews/crews';
import { useRoles } from '../access/access';

/** A person's own terms in force on the sheet's today as shown and edited: the days, or blank for none. */
const termsText = (p: Person) => (p.terms == null ? '' : String(p.terms));

/** A person's tags as shown and edited: sorted, comma and space separated; blank for none. */
const tagsText = (p: Person) => (p.tags ?? []).join(', ');

/** The sheet's people: a form to add (or edit) a person, and the list in list order (by position). */
function People({ user, sheet }: { user: string; sheet: string }) {
  const grades = useSheetGrades(sheet);
  const people = usePeople(sheet);
  const [editing, setEditing] = useEditingPerson();
  const [name, setName] = useState('');
  const [grade, setGrade] = useState<Grade>('A');
  // The day an edit's grade applies from; blank: the sheet's today. A person's first grade applies
  // from the beginning of time.
  const [gradeFrom, setGradeFrom] = useState('');
  // The person's own terms in days; blank for none.
  const [terms, setTerms] = useState('');
  // The day the terms are recorded from; blank: from the beginning of time.
  const [termsFrom, setTermsFrom] = useState('');
  // The person's contact; blank for none.
  const [contact, setContact] = useState('');
  // The person's tags, comma separated; blank for none.
  const [tags, setTags] = useState('');
  const [error, setError] = useState('');
  // The version of the person the editor loaded; a save names it, and is refused when someone else
  // has saved the person since.
  const [version, setVersion] = useState<number | undefined>(undefined);
  const queryClient = useQueryClient();

  const [showRetired, setShowRetired] = useShowRetired();
  const showTerms = useColumnShown(user, sheet, 'terms');
  const showContact = useColumnShown(user, sheet, 'contact');
  const all = people.data ?? [];
  // Retired people get no row at all unless retired people are shown.
  // A restricted user sees only the people of their crews and themselves; until that is known, no one.
  const roles = useRoles(sheet);
  const visible = useVisiblePeople(sheet, user, people.dataUpdatedAt, roles.dataUpdatedAt);
  const seen = visible.data;
  // ...and the people they have added themselves since the sheet was loaded, until it is re-loaded.
  const addedHere = useAddedHere(sheet).data ?? [];
  const shown =
    seen === undefined
      ? []
      : seen.restricted
        ? all.filter((p) => seen.personIds.includes(p.id) || addedHere.includes(p.id))
        : all;
  const listed = showRetired ? shown : shown.filter((p) => p.retiredFrom == null);
  // The screen's own sort: changes only the order shown, never the positions.
  const [sortKey, setSortKey] = usePeopleSort();
  const dues = useDues(sheet);
  const list = sortPeople(listed, sortKey, dues.data?.people);
  const editingPerson = all.find((p) => String(p.id) === editing);

  // The editor named in the URL (e.g. after a browser refresh) fills the form once it is known.
  const [filledFor, setFilledFor] = useState('');
  useEffect(() => {
    if (editingPerson && filledFor !== editing) {
      setName(editingPerson.name);
      setGrade(editingPerson.grade);
      setGradeFrom('');
      setTerms(termsText(editingPerson));
      setTermsFrom('');
      setContact(editingPerson.contact ?? '');
      setTags(tagsText(editingPerson));
      setVersion(editingPerson.version);
      setFilledFor(editing);
    }
  }, [editingPerson, editing, filledFor]);

  const reset = () => {
    setEditing(undefined);
    setFilledFor('');
    setName('');
    setGrade('A');
    setGradeFrom('');
    setTerms('');
    setTermsFrom('');
    setContact('');
    setTags('');
    setVersion(undefined);
    setError('');
  };

  /** Fill the editor with what the store holds for the person now, as a fresh load would. */
  const reload = async (id: number) => {
    await queryClient.invalidateQueries({ queryKey: peopleKey(sheet) });
    const current = queryClient.getQueryData<Person[]>(peopleKey(sheet))?.find((p) => p.id === id);
    if (current) {
      setName(current.name);
      setGrade(current.grade);
      setTerms(termsText(current));
      setContact(current.contact ?? '');
      setTags(tagsText(current));
      setVersion(current.version);
    }
  };

  const once = useSubmitOnce();
  const save = useMutation({
    onSettled: once.release,
    mutationFn: (body: { name: string; grade: Grade; terms: string; termsFrom: string; contact: string; tags: string; gradeFrom?: string; id?: number; version?: number }) =>
      body.id === undefined
        ? postJson<Person>(peoplePath(sheet), { user, name: body.name, grade: body.grade, terms: body.terms, termsFrom: body.termsFrom || null, contact: body.contact, tags: body.tags })
        : putJson<Person>(`${peoplePath(sheet)}/${body.id}`, {
            user,
            name: body.name,
            grade: body.grade,
            gradeFrom: body.gradeFrom || null,
            terms: body.terms,
            termsFrom: body.termsFrom || null,
            contact: body.contact,
            tags: body.tags,
            version: body.version,
          }),
    onSuccess: async (saved, body) => {
      if (body.id === undefined) noteAddedHere(queryClient, sheet, saved.id);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: dueKey(sheet) }),
      ]);
      reset();
    },
    onError: async (e, body) => {
      if (e instanceof HttpError && e.status === 412 && body.id !== undefined) {
        setError('Someone else saved this person since you opened it; the form now shows their values.');
        await reload(body.id);
        return;
      }
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That name or contact is already in use on this sheet or its tree (or the person still clashes); nothing was saved.'
          : 'That person could not be saved.',
      );
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!name.trim()) {
      setError('A name is required.');
      return;
    }
    const days = terms.trim();
    if (!/^\d{0,4}$/.test(days)) {
      // Refused: nothing is saved and the editor closes (the form is left ready for a new person),
      // showing why.
      reset();
      setError('Terms must be blank or a whole number of days, 0 to 9999; nothing was saved.');
      return;
    }
    if (!once.take()) return;
    save.mutate(
      editingPerson
        ? { name: name.trim(), grade, terms: days, termsFrom, contact: contact.trim(), tags, gradeFrom, id: editingPerson.id, version: version ?? editingPerson.version }
        : { name: name.trim(), grade, terms: days, termsFrom, contact: contact.trim(), tags },
    );
  };

  const openEditor = (p: Person) => {
    setError('');
    setName(p.name);
    setGrade(p.grade);
    setGradeFrom('');
    setTerms(termsText(p));
    setTermsFrom('');
    setContact(p.contact ?? '');
    setTags(tagsText(p));
    setVersion(p.version);
    setFilledFor(String(p.id));
    setEditing(String(p.id));
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form onSubmit={submit} data-testid="person-form">
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={name}
            onChange={(e) => {
              setName(e.target.value);
              setError('');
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
              setError('');
            }}
          >
            {grades.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          from{' '}
          <input
            type="date"
            data-testid="person-form-grade-from"
            value={gradeFrom}
            onChange={(e) => {
              setGradeFrom(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="person-form-terms"
            inputMode="numeric"
            value={terms}
            onChange={(e) => {
              setTerms(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          from{' '}
          <input
            type="date"
            data-testid="person-form-terms-from"
            value={termsFrom}
            onChange={(e) => {
              setTermsFrom(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Contact{' '}
          <input
            data-testid="person-form-contact"
            value={contact}
            onChange={(e) => {
              setContact(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <label>
          Tags{' '}
          <input
            data-testid="person-form-tags"
            value={tags}
            onChange={(e) => {
              setTags(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editingPerson ? 'Save' : 'Add'}
        </button>
        {editingPerson && (
          <>
            {' '}
            <button type="button" data-testid="person-form-cancel" onClick={reset}>
              Cancel
            </button>
          </>
        )}
        {error && (
          <p role="alert" data-testid="person-form-error">
            {error}
          </p>
        )}
      </form>
      <PeopleTools.Slot user={user} sheet={sheet} />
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
          value={sortKey}
          onChange={(e) => setSortKey(e.target.value === 'added' ? undefined : (e.target.value as typeof sortKey))}
        >
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>
      {people.isError && <p role="alert" data-testid="people-error">The people could not be loaded.</p>}
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <th>Terms</th>
            <th>Contact</th>
            <th>Tags</th>
            <th />
            <PersonColumns.Slot user={user} sheet={sheet} />
          </tr>
        </thead>
        <tbody>
          {list.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>
                {nameWithGrade(p.name, p.grade)}
              </td>
              <td data-testid="person-grade">{p.grade}</td>
              {showTerms && <td data-testid="person-terms">{termsText(p)}</td>}
              {showContact && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{tagsText(p)}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonCells.Slot user={user} sheet={sheet} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 10, Component: People });
