import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { PersonCells, PersonHead } from '../../slots/defs/personRow';
import { asFlag, asNumber, useSearchParam } from '../../url/useSearchParam';
import { findByNameOrAlias, nameWithGrade, peopleKey, peopleQuery, usePeople, type Grade, type PersonView } from './usePeople';
import { QuickAdd } from './QuickAdd';
import { ColumnChooser, useColumnShown } from './columns';
import { SortSelect, useSortedPeople } from './sort';
import { tagsKey } from '../claims/useClaims';
import { useRoles } from '../access/useAccess';
import { useCrews } from '../crews/useCrews';
import { useGradeCodes } from '../grades/useGrades';

// Which of the sheet's people the user may see on the list: everyone, unless the user is given the
// restricted role; then only the person with the user's name (by name, else alias, as the header
// finds them) and the people of the crews that person
// leads or belongs to. Until the roles (and, for a restricted user, the crews) are read, no one.
function useVisibleTo(sheetId: string, user: string): ((p: PersonView) => boolean) | undefined {
  const roles = useRoles(sheetId);
  const crews = useCrews(sheetId);
  const people = usePeople(sheetId);
  if (!roles.data) return undefined;
  const me = user.trim();
  if (!roles.data.some((r) => r.name === me && r.role === 'restricted')) return () => true;
  if (!crews.data || !people.data) return undefined;
  const self = findByNameOrAlias(people.data, me);
  if (!self) return () => false;
  const ids = new Set<number>([self.id]);
  for (const c of crews.data) {
    if (c.leadId === self.id || c.members.some((m) => m.personId === self.id)) {
      if (c.leadId != null) ids.add(c.leadId);
      for (const m of c.members) ids.add(m.personId);
    }
  }
  return (p) => ids.has(p.id);
}

// `gradeFrom` is the date the form's grade is recorded from; blank takes the sheet's today.
// `terms` is the person's own terms in days; blank for none. `termsFrom` is the date they are recorded
// from; blank records them from the beginning of time. `contact` is blank for none.
// `tags` is comma separated; the server trims, lower-cases and drops repeats.
type Fields = { name: string; grade: Grade; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags: string };
const EMPTY: Fields = { name: '', grade: 'A', gradeFrom: '', terms: '', termsFrom: '', contact: '', tags: '' };

// The body sent for the form: blanks become null; terms are sent as typed and the server refuses
// anything but a whole number of days.
const body = (f: Fields) => ({ ...f, gradeFrom: f.gradeFrom || null, termsFrom: f.termsFrom || null, terms: f.terms.trim() || null, contact: f.contact.trim() || null });

// The people on the sheet: a form that adds a person, or edits one whose editor is open (the
// `editPerson` search param), and the list of everyone in list order (each person's position). The editor
// remembers the version of the person it loaded; if someone else has saved the person since, the
// save is refused and the editor is re-filled with the person as the store now holds them.
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const people = usePeople(sheetId);
  const [editing, setEditing] = useSearchParam('editPerson', asNumber);
  // Retired people are left out of the list unless this is on. It belongs to the screen (the URL),
  // so it starts off and loading a sheet leaves it as it is.
  const [showRetired, setShowRetired] = useSearchParam('showRetired', asFlag);
  // The rows as this screen shows them: sorted by its own sort key (list order is unchanged).
  // A restricted user sees only their own crews' people (see useVisibleTo).
  const visible = useVisibleTo(sheetId, user);
  const shown = useSortedPeople(sheetId, (people.data ?? []).filter((p) => (showRetired || !p.retired) && visible !== undefined && visible(p)));
  const [fields, setFields] = useState<Fields>(EMPTY);
  const [version, setVersion] = useState<number | undefined>(undefined);
  const showTerms = useColumnShown(user, 'terms');
  const showContact = useColumnShown(user, 'contact');
  const queryClient = useQueryClient();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;

  const save = useSingleFlightMutation({
    mutationFn: ({ id, f, v }: { id: number | undefined; f: Fields; v: number | undefined }) =>
      id === undefined
        ? postJson<PersonView>(base, { ...body(f), user })
        : putJson<PersonView>(`${base}/${id}`, { ...body(f), user, version: v }),
    onSuccess: async () => {
      setFields(EMPTY);
      setVersion(undefined);
      setFilledFor(undefined);
      setEditing(undefined);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      await queryClient.invalidateQueries({ queryKey: tagsKey(sheetId) });
    },
    onError: async (err, { id }) => {
      if (id === undefined) return;
      if (!(err instanceof HttpError && err.status === 412)) {
        // A refused edit changes nothing: the editor is closed (the form goes back to adding a
        // person) and the error stays shown until the form is changed or submitted again.
        setFields(EMPTY);
        setVersion(undefined);
        setFilledFor(undefined);
        setEditing(undefined);
        return;
      }
      // Someone else saved this person: show the editor (and the list) as the store holds them now.
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      const now = (await queryClient.fetchQuery(peopleQuery(sheetId))).find((x) => x.id === id);
      if (now) fill(now);
    },
  });

  // An editor left open in the URL (a re-load remounts this panel) is filled from the store, or
  // closed when that person is not on this sheet.
  const [filledFor, setFilledFor] = useState<number | undefined>(undefined);
  useEffect(() => {
    if (editing === undefined || editing === filledFor || !people.data) return;
    const p = people.data.find((x) => x.id === editing);
    if (p) {
      fill(p);
    } else {
      setEditing(undefined);
    }
  }, [editing, filledFor, people.data]); // eslint-disable-line react-hooks/exhaustive-deps

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    save.reset();
  };

  const fill = (p: PersonView) => {
    setFields({ name: p.name, grade: p.grade, gradeFrom: '', terms: p.ownTerms == null ? '' : String(p.ownTerms), termsFrom: '', contact: p.contact ?? '', tags: p.tags });
    setVersion(p.version);
    setFilledFor(p.id);
  };

  const openEditor = (p: PersonView) => {
    save.reset();
    fill(p);
    setEditing(p.id);
  };

  const cancel = () => {
    save.reset();
    setFields(EMPTY);
    setVersion(undefined);
    setFilledFor(undefined);
    setEditing(undefined);
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form
        data-testid="person-form"
        onSubmit={(e) => {
          e.preventDefault();
          save.reset();
          // The name is sent as typed; the server trims it and refuses a blank or taken one.
          save.mutate({ id: editing, f: fields, v: version });
        }}
      >
        <label>
          Name{' '}
          <input
            data-testid="person-form-name"
            value={fields.name}
            onChange={(e) => change({ name: e.target.value })}
          />
        </label>{' '}
        <label>
          Grade{' '}
          <select
            data-testid="person-form-grade"
            value={fields.grade}
            onChange={(e) => change({ grade: e.target.value as Grade })}
          >
            {gradeCodes.map((g) => (
              <option key={g} value={g}>
                {g}
              </option>
            ))}
          </select>
        </label>{' '}
        <label>
          From{' '}
          <input
            type="date"
            data-testid="person-form-grade-from"
            value={fields.gradeFrom}
            onChange={(e) => change({ gradeFrom: e.target.value })}
          />
        </label>{' '}
        <label>
          Terms{' '}
          <input
            data-testid="person-form-terms"
            inputMode="numeric"
            size={5}
            value={fields.terms}
            onChange={(e) => change({ terms: e.target.value })}
          />{' '}
          days
        </label>{' '}
        <label>
          Terms from{' '}
          <input
            type="date"
            data-testid="person-form-terms-from"
            value={fields.termsFrom}
            onChange={(e) => change({ termsFrom: e.target.value })}
          />
        </label>{' '}
        <label>
          Contact{' '}
          <input
            data-testid="person-form-contact"
            value={fields.contact}
            onChange={(e) => change({ contact: e.target.value })}
          />
        </label>{' '}
        <label>
          Tags{' '}
          <input
            data-testid="person-form-tags"
            placeholder="comma separated"
            value={fields.tags}
            onChange={(e) => change({ tags: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editing === undefined ? 'Add person' : 'Save person'}
        </button>
        {editing !== undefined && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {save.isError && (
          <p role="alert" data-testid="person-form-error">
            {save.error instanceof HttpError && save.error.status === 412
              ? 'Someone else saved this person after you opened it. The form now shows their changes.'
              : save.error instanceof HttpError && save.error.status === 409
                ? 'That name or contact is already in use on this sheet.'
                : 'A person needs a name, a grade of A, B or C, and terms (if any) as a whole number of days.'}
          </p>
        )}
      </form>
      <QuickAdd sheetId={sheetId} user={user} />
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked || undefined)}
        />{' '}
        Show retired
      </label>{' '}
      <SortSelect />
      <ColumnChooser user={user} />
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
            <PersonHead.Slot sheetId={sheetId} user={user} />
          </tr>
        </thead>
        <tbody>
          {shown.map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name" style={{ whiteSpace: 'pre' }}>
                {nameWithGrade(p)}
              </td>
              <td data-testid="person-grade">{p.grade}</td>
              {showTerms && <td data-testid="person-terms">{p.terms ?? ''}</td>}
              {showContact && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{p.tags}</td>
              <td data-testid="person-origin">{p.origin ?? ''}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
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
