import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { PeopleHead, PersonRow } from '../../slots/defs/personRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import { asFlag, asNumber, asString, useSearchParam } from '../../url/useSearchParam';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SHOW_RETIRED, nameWithGrade, peopleKey, usePeople } from './people';
import type { Person } from './people';
import { useGradeCodes } from '../grades/grades';
import { AMOUNT, claimsKey } from '../claims/claims';
import { usePersonDueOf } from '../rates/rates.slot';
import { useShowsColumn } from '../columns/columns';
import { useSettings } from '../roles/roles';
import { useCrews } from '../crews/crews';

const sameName = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();

/** Which people the user may see on the list: everyone, unless their role on the sheet is
 *  restricted — then only the person with their name and the people of every crew that person
 *  leads or belongs to. Nothing is shown until the roles and crews are known. */
function useSeesPerson(sheetId: string, user: string): (p: Person) => boolean {
  const settings = useSettings(sheetId);
  const crews = useCrews(sheetId);
  if (!settings.data) return () => false;
  const role = settings.data.roles.find((r) => r.user === user)?.role ?? 'clerk';
  if (role !== 'restricted') return () => true;
  if (!crews.data) return () => false;
  const ids = new Set<number>();
  for (const c of crews.data) {
    const all = [c.lead, ...c.members];
    if (all.some((m) => sameName(m.name, user))) {
      for (const m of all) {
        ids.add(m.personId);
      }
    }
  }
  return (p) => ids.has(p.id) || sameName(p.name, user);
}

/** How this screen orders the people list. Only the display changes: the stored list order, the
 *  rollups and every action that works in list order are untouched. Kept in the URL, so it is
 *  each user's own screen. */
const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey =>
  (SORT_KEYS as readonly unknown[]).includes(raw) ? (raw as SortKey) : 'added';
/** Names compare as the app compares them: trimmed, case ignored. */
const nameKey = (name: string) => name.trim().toLowerCase();
const cmp = <T,>(a: T, b: T) => (a < b ? -1 : a > b ? 1 : 0);

/** The people in the order the screen shows them; equal keys keep list order (a stable sort). */
function sortPeople(people: Person[], key: SortKey, dueOf: (p: Person) => bigint | null): Person[] {
  if (key === 'added') return people;
  const keyed = people.map((p, i) => ({ p, i, due: key === 'due-total' ? dueOf(p) : null }));
  keyed.sort((a, b) => {
    let c = 0;
    if (key === 'name') c = cmp(nameKey(a.p.name), nameKey(b.p.name));
    else if (key === 'grade') c = cmp(a.p.grade, b.p.grade);
    else if (a.due === null || b.due === null) c = a.due === b.due ? 0 : a.due === null ? 1 : -1;
    else c = cmp(a.due, b.due);
    return c || a.i - b.i;
  });
  return keyed.map((k) => k.p);
}

type QuickFields = { name: string; amount: string };
const QUICK_EMPTY: QuickFields = { name: '', amount: '' };

/** The quick-add bar: a name and an amount make a draft claim dated the sheet's today; a name not
 *  on the sheet adds that person first, with grade A. */
function QuickAdd({ sheetId, user }: { sheetId: string; user: string }) {
  const [fields, setFields] = useState<QuickFields>(QUICK_EMPTY);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const add = useMutation({
    mutationFn: (f: QuickFields) =>
      postJson(`/api/sheets/${encodeURIComponent(sheetId)}/quick-add`, {
        user,
        name: f.name.trim(),
        amount: f.amount.trim(),
      }),
    onSuccess: async () => {
      setFields(QUICK_EMPTY);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
    },
    onError: (e) => {
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That claim could not be added: its due-by is in a closed period, or the name is in use.'
          : 'That claim could not be added.',
      );
    },
  });
  const once = useSubmitOnce();

  const change = (f: Partial<QuickFields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (fields.name.trim() === '') {
      setError('Enter a name.');
      return;
    }
    if (!AMOUNT.test(fields.amount.trim())) {
      setError('Enter an amount of 0.00 or more, with up to two decimals.');
      return;
    }
    once(() => add.mutateAsync(fields));
  };

  return (
    <form data-testid="quick-form" onSubmit={submit}>
      <strong>Quick add</strong>{' '}
      <label>
        Name{' '}
        <input data-testid="quick-name" value={fields.name} onChange={(e) => change({ name: e.target.value })} />
      </label>{' '}
      <label>
        Amount{' '}
        <input
          data-testid="quick-amount"
          inputMode="decimal"
          value={fields.amount}
          onChange={(e) => change({ amount: e.target.value })}
        />
      </label>{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Add claim
      </button>
      {error && (
        <p role="alert" data-testid="quick-error">
          {error}
        </p>
      )}
    </form>
  );
}

/** `gradeFrom` is the date the form's grade applies from; blank means the sheet's today. `terms`
 *  is the person's own terms in days; blank for none. `termsFrom` is the date the terms apply
 *  from (keeping those recorded from other dates); blank means from the beginning of time. */
type Fields = { name: string; grade: string; gradeFrom: string; terms: string; termsFrom: string; contact: string; tags: string };
const EMPTY: Fields = { name: '', grade: 'A', gradeFrom: '', terms: '', termsFrom: '', contact: '', tags: '' };

/** The editor's fields for a person: their terms from the beginning of time (the from-date is blank). */
const fieldsOf = (p: Person): Fields => ({
  name: p.name,
  grade: p.grade,
  gradeFrom: '',
  terms: termsText(p.startTerms !== undefined ? p.startTerms : p.terms),
  termsFrom: '',
  contact: p.contact ?? '',
  tags: tagsText(p.tags),
});

/** A person's own terms as entered: a whole number of days, 0 or more, or blank for none. */
const TERMS = /^\d{1,5}$/;
const termsText = (t: number | null) => (t === null || t === undefined ? '' : String(t));
/** A person's tags as shown: sorted, comma and space separated. */
const tagsText = (tags: string[] | undefined) => (tags ?? []).join(', ');

/** The sheet's people: a form that adds a person (or edits the one opened), and the list. */
function People({ sheetId, user }: { sheetId: string; user: string }) {
  const gradeCodes = useGradeCodes(sheetId);
  const shows = useShowsColumn(sheetId, user);
  const people = usePeople(sheetId);
  // Retired people are left out of the list unless "show retired" is on.
  const [showRetired] = useSearchParam(SHOW_RETIRED, asFlag);
  const [sortRaw, setSort] = useSearchParam('sortBy', asString);
  const sortKey = asSortKey(sortRaw);
  const dueOf = usePersonDueOf(sheetId, user);
  const sees = useSeesPerson(sheetId, user);
  // Which person's editor is open lives in the URL.
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [fields, setFields] = useState<Fields>(EMPTY);
  // The version of the person the editor loaded; a save is refused if someone saved since.
  const [version, setVersion] = useState<number | undefined>(undefined);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;
  const save = useMutation({
    mutationFn: (f: Fields) => {
      const terms = f.terms.trim();
      const body = {
        user,
        name: f.name,
        grade: f.grade,
        gradeFrom: f.gradeFrom === '' ? null : f.gradeFrom,
        terms: terms === '' ? null : Number(terms),
        termsFrom: f.termsFrom === '' ? null : f.termsFrom,
        contact: f.contact.trim() === '' ? null : f.contact,
        tags: f.tags,
      };
      return editingId === undefined
        ? postJson<Person>(base, body)
        : putJson<Person>(`${base}/${editingId}`, { ...body, version });
    },
    onSuccess: async () => {
      setFields(EMPTY);
      setVersion(undefined);
      setEditingId(undefined);
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    },
    onError: async (e) => {
      if (e instanceof HttpError && e.status === 412) {
        // Someone else saved this person since the editor loaded it: show what is stored now.
        await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
        const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editingId);
        if (current) {
          setFields(fieldsOf(current));
          setVersion(current.version);
        }
        setError('Someone else saved this person since you opened it. The form now shows their changes.');
        return;
      }
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That name or contact is already in use on this sheet.'
          : 'That person could not be saved.',
      );
    },
  });
  const once = useSubmitOnce();

  const change = (f: Partial<Fields>) => {
    setFields((prev) => ({ ...prev, ...f }));
    setError('');
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (fields.name.trim() === '') {
      setError('Enter a name.');
      return;
    }
    if (fields.terms.trim() !== '' && !TERMS.test(fields.terms.trim())) {
      // Refused: nothing is saved and the editor is closed, so the form is back to adding a person.
      setFields(EMPTY);
      setVersion(undefined);
      setEditingId(undefined);
      setError('Those terms are not a whole number of days, so nothing was saved.');
      return;
    }
    once(() => save.mutateAsync(fields));
  };

  const openEditor = (p: Person) => {
    setError('');
    setFields(fieldsOf(p));
    setVersion(p.version);
    setEditingId(p.id);
  };

  const cancel = () => {
    setError('');
    setFields(EMPTY);
    setVersion(undefined);
    setEditingId(undefined);
  };

  return (
    <section data-testid="people-panel">
      <h2>People</h2>
      <form data-testid="person-form" onSubmit={submit}>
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
            onChange={(e) => change({ grade: e.target.value })}
          >
            {gradeCodes.map((g) => (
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
            value={fields.gradeFrom}
            onChange={(e) => change({ gradeFrom: e.target.value })}
          />
        </label>{' '}
        <label>
          Terms (days){' '}
          <input
            data-testid="person-form-terms"
            inputMode="numeric"
            value={fields.terms}
            onChange={(e) => change({ terms: e.target.value })}
          />
        </label>{' '}
        <label>
          from{' '}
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
            aria-label="Tags (comma separated)"
            data-testid="person-form-tags"
            value={fields.tags}
            onChange={(e) => change({ tags: e.target.value })}
          />
        </label>{' '}
        <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
          {editingId === undefined ? 'Add' : 'Save'}
        </button>
        {editingId !== undefined && (
          <button type="button" data-testid="person-form-cancel" onClick={cancel}>
            Cancel
          </button>
        )}
        {error && (
          <p role="alert" data-testid="person-form-error">
            {error}
          </p>
        )}
      </form>
      <QuickAdd sheetId={sheetId} user={user} />
      <label>
        Sort by{' '}
        <select
          data-testid="sort-by"
          value={sortKey}
          onChange={(e) => setSort(e.target.value === 'added' ? undefined : e.target.value)}
        >
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>
      <table data-testid="people-list">
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            {shows('terms') && <th>Terms</th>}
            {shows('contact') && <th>Contact</th>}
            <th>Tags</th>
            <th>Clashing</th>
            <th>From sheet</th>
            <th />
            <PeopleHead.Slot sheetId={sheetId} user={user} />
          </tr>
        </thead>
        <tbody>
          {sortPeople((people.data ?? []).filter((p) => (showRetired || !p.retired) && sees(p)), sortKey, dueOf).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{nameWithGrade(p)}</td>
              <td data-testid="person-grade">{p.grade}</td>
              {shows('terms') && <td data-testid="person-terms">{termsText(p.terms)}</td>}
              {shows('contact') && <td data-testid="person-contact">{p.contact ?? ''}</td>}
              <td data-testid="person-tags">{tagsText(p.tags)}</td>
              <td data-testid="person-clashing">{p.clashing ? 'yes' : 'no'}</td>
              <td data-testid="person-origin">{p.origin ?? ''}</td>
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p)}>
                  Edit
                </button>
              </td>
              <PersonRow.Slot sheetId={sheetId} user={user} person={p} />
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 10, Component: People });
