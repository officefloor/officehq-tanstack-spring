import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns, PersonDetail } from '../../slots/defs/personColumns';
import { HttpError, getJson, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useGrades, SORT_KEYS, gradeOn, nameKey, shownName, peopleKey, usePeople, useShowRetired, useSortBy } from './people';
import type { SortKey } from './people';
import { personDueTotal } from '../rates/rates.slot';
import { useRateByGrade, useRates } from '../rates/rates';
import { useClaims } from '../claims/claims';
import { useSheetFloor, useSheetLate } from '../sheet/sheet';
import { useSheetToday } from '../sheet/sheet';
import { tagsKey } from '../claims/claims';
import type { Person } from './people';
import { COLUMN_KEYS, setColumnShown, useHiddenColumns } from './columns';
import { useMyRole } from '../roles/roles';
import { useCrews } from '../crews/crews';
import { markAddedHere, useAddedHere } from './addedHere';

/**
 * Who of the people the signed-in user may see on the list: everyone, unless their role is restricted —
 * then only the person with the user's name and the people (leads and members) of the crews that person
 * leads or belongs to. Nobody while the role (or, for a restricted user, the crews) is still loading.
 * Only the list is narrowed: every other figure stays over everyone on the sheet. A restricted user
 * also keeps seeing the people this screen added since the sheet was loaded (see `addedHere`).
 */
function useVisibleTo(): (p: Person) => boolean {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const role = useMyRole();
  const people = usePeople();
  const crews = useCrews();
  const added = useAddedHere(sheet);
  if (role === undefined) return () => false;
  if (role !== 'restricted') return () => true;
  if (!people.isSuccess || !crews.isSuccess) return () => false;
  const me = people.data.find((p) => nameKey(p.name) === nameKey(user.trim()));
  if (!me) return (p) => added.has(p.id);
  const ids = new Set<number>([me.id, ...added]);
  for (const c of crews.data) {
    if (c.leadId === me.id || c.members.some((m) => m.personId === me.id)) {
      if (c.leadId !== null) ids.add(c.leadId);
      c.members.forEach((m) => ids.add(m.personId));
    }
  }
  return (p) => ids.has(p.id);
}

// The people on the sheet: one form that adds a person, or — once a person's editor is opened —
// saves that person; and the list of everyone, in the order they were added (retired people only
// when "show retired" is on).
function People() {
  const [sheet] = useCurrentSheet();
  const [showRetired, setShowRetired] = useShowRetired();
  const [sortBy, setSortBy] = useSortBy();
  // a fresh form (nothing typed, no editor open, no old error) for each sheet loaded; the
  // show-retired box belongs to the screen, so loading a sheet leaves it as it is
  return (
    <>
      <label>
        <input
          type="checkbox"
          data-testid="show-retired"
          checked={showRetired}
          onChange={(e) => setShowRetired(e.target.checked)}
        />{' '}
        Show retired
      </label>{' '}
      <label>
        Sort by{' '}
        <select data-testid="sort-by" value={sortBy} onChange={(e) => setSortBy(e.target.value as SortKey)}>
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>{' '}
      <ColumnChooser />
      <PeoplePanel key={sheet} />
    </>
  );
}

/** One checkbox per switchable column of the people list: this screen's own choice. */
function ColumnChooser() {
  const hidden = useHiddenColumns();
  return (
    <fieldset data-testid="columns-chooser">
      <legend>Columns</legend>
      {COLUMN_KEYS.map((k) => (
        <label key={k}>
          <input
            type="checkbox"
            data-testid={`column-${k}`}
            checked={!hidden.has(k)}
            onChange={(e) => setColumnShown(k, e.target.checked)}
          />{' '}
          {k}{' '}
        </label>
      ))}
    </fieldset>
  );
}

// the grade's from-date: blank takes the sheet's today (an add's grade applies from the beginning of time)
// terms: the person's own terms (days), blank for none; termsFrom: the date they apply from (blank:
// from the beginning of time, so the editor shows the terms from the beginning of time)
// contact: the person's contact, blank for none
// tags: comma separated (trimmed, lower-cased, repeats dropped by the server), blank for none
type Form = { name: string; grade: string; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags: string };
const EMPTY: Form = { name: '', grade: 'A', gradeFrom: '', terms: '', termsFrom: '', contact: '', tags: '' };

/** The person's own terms in force on the sheet's today, as shown: blank for none. */
const termsText = (p: Person) => (p.terms === null || p.terms === undefined ? '' : String(p.terms));

/** The person's own terms from the beginning of time, as edited with a blank from-date: blank for none. */
const baseTermsText = (p: Person) => (p.baseTerms === null || p.baseTerms === undefined ? '' : String(p.baseTerms));

/** The person's tags as shown: sorted, comma and space separated; blank for none. */
const tagsText = (p: Person) => (p.tags ? p.tags.split(',').join(', ') : '');

/**
 * The people as this user's screen orders them: in list order (added), or by name (as names are
 * compared), grade today or due-total (n/a last); equal keys keep list order. Only the screen's
 * order changes — positions and everything worked in list order are untouched.
 */
function useSorted(people: Person[], today: string | undefined): Person[] {
  const [sortBy] = useSortBy();
  const claims = useClaims();
  const rates = useRates();
  const byGrade = useRateByGrade();
  const floor = useSheetFloor();
  const late = useSheetLate();
  if (sortBy === 'added') return people;
  let key: (p: Person) => string | number | null;
  if (sortBy === 'name') key = (p) => nameKey(p.name);
  else if (sortBy === 'grade') key = (p) => (today ? gradeOn(p, today) ?? null : p.grade);
  else {
    if (!claims.isSuccess || !rates.isSuccess || !floor || !late) return people;
    key = (p) => {
      const due = personDueTotal(p, claims.data, rates.data, byGrade, floor, late);
      const n = Number(due);
      return due === '' || !Number.isFinite(n) ? null : n;
    };
  }
  const keyed = people.map((p, i) => ({ p, i, k: key(p) }));
  keyed.sort((a, b) => {
    if (a.k === null || b.k === null) return a.k === b.k ? a.i - b.i : a.k === null ? 1 : -1;
    return a.k < b.k ? -1 : a.k > b.k ? 1 : a.i - b.i;
  });
  return keyed.map((x) => x.p);
}

function PeoplePanel() {
  const grades = useGrades();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const people = usePeople();
  const today = useSheetToday();
  const [showRetired] = useShowRetired();
  const hiddenColumns = useHiddenColumns();
  const visible = useVisibleTo();
  const shown = useSorted((people.data ?? []).filter((p) => (showRetired || !p.retired) && visible(p)), today);
  const queryClient = useQueryClient();
  const [form, setForm] = useState<Form>(EMPTY);
  // the person whose editor is open, and the version of them it loaded
  const [editing, setEditing] = useState<{ id: number; version: number } | null>(null);

  const save = useMutation({
    mutationFn: async (v: { editing: { id: number; version: number } | null } & Form) => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}/people`;
      const body = { name: v.name.trim(), grade: v.grade, terms: v.terms.trim(), contact: v.contact.trim(), tags: v.tags, by: user };
      if (v.editing === null) return postJson<Person>(base, body);
      try {
        return await putJson<Person>(`${base}/${v.editing.id}`, {
          ...body,
          gradeFrom: v.gradeFrom.trim(),
          termsFrom: v.termsFrom.trim(),
          version: v.editing.version,
        });
      } catch (e) {
        if (e instanceof HttpError && e.status === 412) {
          // someone else saved this person since the editor loaded them: re-read the sheet's people
          // (before the error shows) and put their current values in the form
          const now = await getJson<Person[]>(base);
          queryClient.setQueryData(peopleKey(sheet), now);
          const current = now.find((p) => p.id === v.editing!.id);
          if (current) {
            setEditing({ id: current.id, version: current.version });
            setForm({ name: current.name, grade: current.grade, gradeFrom: '', terms: baseTermsText(current), termsFrom: '', contact: current.contact ?? '', tags: tagsText(current) });
          }
        }
        throw e;
      }
    },
    onError: (e, v) => {
      // an edit refused for its values (400) closes the editor, its error still showing, so the form
      // is free for the next add; a clash (409) or a stale version (412) keeps it open
      if (v.editing !== null && e instanceof HttpError && e.status === 400) {
        setForm(EMPTY);
        setEditing(null);
      }
    },
    onSuccess: async (saved, v) => {
      if (v.editing === null) markAddedHere(sheet, saved.id);
      setForm(EMPTY);
      setEditing(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheet) }),
        queryClient.invalidateQueries({ queryKey: tagsKey(sheet) }),
      ]);
    },
  });
  const submitSave = useSubmitOnce(save);

  if (!user || !sheet) return null;

  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    save.reset();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitSave({ editing, ...form });
  };

  const openEditor = (p: Person) => {
    save.reset();
    setEditing({ id: p.id, version: p.version });
    setForm({ name: p.name, grade: gradeOn(p, today) ?? p.grade, gradeFrom: '', terms: baseTermsText(p), termsFrom: '', contact: p.contact ?? '', tags: tagsText(p) });
  };

  const cancel = () => {
    save.reset();
    setEditing(null);
    setForm(EMPTY);
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <form onSubmit={submit} data-testid="person-form">
        <input
          data-testid="person-form-name"
          placeholder="Name"
          value={form.name}
          onChange={(e) => change({ name: e.target.value })}
        />
        <select
          data-testid="person-form-grade"
          value={form.grade}
          onChange={(e) => change({ grade: e.target.value })}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
        <input
          data-testid="person-form-grade-from"
          placeholder="Grade from yyyy-mm-dd (today)"
          value={form.gradeFrom}
          onChange={(e) => change({ gradeFrom: e.target.value })}
        />
        <input
          data-testid="person-form-terms"
          placeholder="Terms (days; blank: none)"
          value={form.terms}
          onChange={(e) => change({ terms: e.target.value })}
        />
        <input
          data-testid="person-form-terms-from"
          placeholder="Terms from yyyy-mm-dd (blank: always)"
          value={form.termsFrom}
          onChange={(e) => change({ termsFrom: e.target.value })}
        />
        <input
          data-testid="person-form-contact"
          placeholder="Contact (blank: none)"
          value={form.contact}
          onChange={(e) => change({ contact: e.target.value })}
        />
        <input
          data-testid="person-form-tags"
          placeholder="Tags (comma separated)"
          value={form.tags}
          onChange={(e) => change({ tags: e.target.value })}
        />
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editing === null ? 'Add person' : 'Save'}
        </button>
        {editing !== null && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {save.isError && (
          <span data-testid="person-form-error">
            {save.error instanceof HttpError && save.error.status === 412
              ? 'Someone else saved this person meanwhile; the form now shows their current values.'
              : save.error instanceof HttpError && save.error.status === 409
                ? 'That name or contact is already in use on this sheet.'
                : 'Enter a name, a grade (A, B or C) and terms of 0 to 36500 days, or blank.'}
          </span>
        )}
      </form>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            {!hiddenColumns.has('terms') && <th>Terms</th>}
            {!hiddenColumns.has('contact') && <th>Contact</th>}
            <th>Tags</th>
            <PersonColumnHeads.Slot />
            <th />
          </tr>
        </thead>
        {shown.map((p) => (
          // one body per person: their row, and under it what features show for them (inside the
          // person's row element, so it belongs to that person)
          <tbody key={p.id} data-testid={`person-row-${p.id}`}>
            <tr>
              <td data-testid="person-name">{shownName(p, today)}</td>
              <td data-testid="person-grade">{gradeOn(p, today)}</td>
              {!hiddenColumns.has('terms') && <td data-testid="person-terms">{termsText(p)}</td>}
              {!hiddenColumns.has('contact') && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{tagsText(p)}</td>
              <PersonColumns.Slot person={p} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
            </tr>
            <tr>
              <td colSpan={100}>
                <PersonDetail.Slot person={p} />
              </td>
            </tr>
          </tbody>
        ))}
      </table>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10, Component: People });
