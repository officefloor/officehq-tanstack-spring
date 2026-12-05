import { Col } from '../columns/columns';
import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HttpError } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { asNumber, asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { GRADES, addPerson, nameShown, peopleKey, personTagsShown, updatePerson, usePeople } from './peopleQuery';
import type { Person, PersonInput } from './peopleQuery';
import { AMOUNT, claimsKey, quickAdd } from '../claims/claimsQuery';
import { useShowRetired } from '../retire/showRetired';
import { useClaims } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { useRates, NA } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import { dueTotal } from '../rates/dueTotal';
import { useSheetToday } from '../sheet/sheetQuery';
import { useFloor, useLate } from '../settings/settingsQuery';
import { usePeopleShown } from '../crews/crewsQuery';
import type { Late } from '../claims/overdue';
import { useSheetGrades } from '../grades/gradesQuery';

/** The keys the people list can be sorted by on the screen; `added` is list order. */
const SORT_KEYS = ['added', 'name', 'grade', 'due-total'] as const;
type SortKey = (typeof SORT_KEYS)[number];
const asSortKey = (raw: unknown): SortKey => {
  const s = asString(raw);
  return (SORT_KEYS as readonly string[]).includes(s) ? (s as SortKey) : 'added';
};

/** A name as names are compared: trimmed and lower-cased. */
/** The person's own terms from the beginning of time (older servers sent only `terms`). */
const baseTermsOf = (p: Person) => (p.baseTerms === undefined ? p.terms : p.baseTerms);
/** Terms as the form shows them: blank for none. */
const termsText = (terms: number | null) => (terms == null ? '' : String(terms));

const nameKey = (name: string) => name.trim().toLowerCase();
const cmp = (a: string, b: string) => (a < b ? -1 : a > b ? 1 : 0);

/** The people as the screen shows them, sorted by the key; equal keys keep list order (a stable
 *  sort). Only the display changes: list order itself is untouched. */
function sortPeople(
  people: Person[],
  key: SortKey,
  due: { claims?: Claim[]; rates?: Rate[]; today?: string; floor?: string; late?: Late },
): Person[] {
  if (key === 'added') return people;
  if (key === 'name') return [...people].sort((a, b) => cmp(nameKey(a.name), nameKey(b.name)));
  if (key === 'grade') return [...people].sort((a, b) => cmp(a.grade, b.grade));
  const { claims, rates, today, floor, late } = due;
  if (!claims || !rates || !today || !floor || !late) return people;
  const totals = new Map(people.map((p) => {
    const t = dueTotal(p, claims, rates, today, floor, late, people);
    return [p.id, t === NA ? Number.POSITIVE_INFINITY : Number(t)] as const;
  }));
  return [...people].sort((a, b) => (totals.get(a.id) ?? 0) - (totals.get(b.id) ?? 0));
}

// The people on the sheet: a form that adds a person (or saves the one being edited — URL search
// param `editPerson`), and the list of everyone in list order — retired people
// only while "show retired" is on.
function People() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  // A restricted user sees only some of the rows; until that is known, no row is shown.
  const shown = usePeopleShown(sheetId, user, sheet.isSuccess);
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [showRetired] = useShowRetired();
  // How this user's screen sorts the list (URL search param `sort`); list order by default.
  const [sortKey, setSortKey] = useSearchParam('sort', asSortKey);
  const claims = useClaims(sheetId, user);
  const rates = useRates(sheetId, user);
  const today = useSheetToday(sheetId, user);
  const floor = useFloor(sheetId, user);
  const late = useLate(sheetId, user);
  // An error from an edit that was refused and closed, shown on the form that replaces the editor.
  const [carriedError, setCarriedError] = useState('');
  // Bumped each time an editor is opened, so pressing Edit (again) loads the person's current values.
  const [opened, setOpened] = useState(0);

  if (!user || !sheet.data) return null;

  const editing = people.data?.find((p) => p.id === editingId);
  const openEditor = (id: number) => {
    setCarriedError('');
    setOpened((n) => n + 1);
    setEditingId(id);
  };

  return (
    <section data-testid="people">
      <h2>People</h2>
      <PersonForm
        key={editing ? `edit-${editing.id}-${opened}` : 'add'}
        sheetId={sheetId}
        user={user}
        editing={editing}
        initialError={carriedError}
        onDone={() => setEditingId(undefined)}
        onRefusedEdit={(message) => {
          setCarriedError(message);
          setEditingId(undefined);
        }}
      />
      <QuickAddBar sheetId={sheetId} user={user} />
      <label>
        Sort by{' '}
        <select
          data-testid="sort-by"
          value={sortKey}
          onChange={(e) => setSortKey(e.target.value === 'added' ? undefined : asSortKey(e.target.value))}
        >
          {SORT_KEYS.map((k) => (
            <option key={k} value={k}>
              {k}
            </option>
          ))}
        </select>
      </label>
      {people.isError && <p role="alert">The people could not be loaded.</p>}
      <table>
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <Col id="terms"><th>Terms</th></Col>
            <Col id="contact"><th>Contact</th></Col>
            <th>Tags</th>
            <th>From sheet</th>
            <PersonColumnHeads.Slot />
            <th />
          </tr>
        </thead>
        <tbody>
          {sortPeople(
            (shown.data ? (people.data ?? []) : [])
              .filter((p) => showRetired || !p.retired)
              .filter((p) => !shown.data?.restricted || shown.data.ids.includes(p.id)),
            sortKey,
            { claims: claims.data, rates: rates.data, today, floor, late },
          ).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{nameShown(p)}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <Col id="terms"><td data-testid="person-terms">{p.terms ?? ''}</td></Col>
              <Col id="contact"><td data-testid="person-contact">{p.contact ?? ''}</td></Col>
              <td data-testid="person-tags">{personTagsShown(p)}</td>
              <td data-testid="person-origin">{p.origin ?? ''}</td>
              <PersonColumnCells.Slot person={p} sheetId={sheetId} user={user} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => openEditor(p.id)}>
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

function PersonForm({
  sheetId,
  user,
  editing,
  initialError,
  onDone,
  onRefusedEdit,
}: {
  sheetId: string;
  user: string;
  editing?: Person;
  /** An error carried over from an editor that was closed because its save was refused. */
  initialError: string;
  onDone: () => void;
  /** An edit refused for a value the form gave: the editor closes, showing the error on the form. */
  onRefusedEdit: (message: string) => void;
}) {
  const grades = useSheetGrades();
  const queryClient = useQueryClient();
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState(editing?.grade ?? 'A');
  // The date the grade applies from; blank takes the sheet's today.
  const [gradeFrom, setGradeFrom] = useState('');
  // The person's own terms in days; blank for none. An editor starts from the terms recorded from the
  // beginning of time, so a save that leaves them records nothing new.
  const [terms, setTerms] = useState(editing ? termsText(baseTermsOf(editing)) : '');
  // The date the terms apply from; blank records them from the beginning of time.
  const [termsFrom, setTermsFrom] = useState('');
  // The person's contact; blank for none.
  const [contact, setContact] = useState(editing?.contact ?? '');
  // The person's tags, comma separated; blank for none.
  const [tags, setTags] = useState(editing ? personTagsShown(editing) : '');
  const [error, setError] = useState(initialError);
  // The version of the person this editor loaded: the save is refused if someone saved it since.
  const [version, setVersion] = useState(editing?.version ?? 0);
  // Whether this form is still on screen: a save that answers after another person's editor
  // replaced it must not close that editor.
  const mounted = useRef(true);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
    };
  }, []);

  // Someone else saved the person meanwhile: re-read the sheet's people and show the current
  // values (and remember their version), so saving again from here works.
  const reloadEditing = async () => {
    if (!editing) return;
    await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editing.id);
    if (current) {
      setName(current.name);
      setGrade(current.grade);
      setTerms(termsText(baseTermsOf(current)));
      setContact(current.contact ?? '');
      setTags(personTagsShown(current));
      setVersion(current.version);
    }
  };

  const save = useSingleMutation({
    mutationFn: (input: PersonInput) =>
      editing ? updatePerson(sheetId, editing.id, version, input, user) : addPerson(sheetId, input, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      if (!mounted.current) return;
      if (editing) {
        onDone();
      } else {
        setName('');
        setGrade('A');
        setGradeFrom('');
        setTerms('');
        setTermsFrom('');
        setContact('');
        setTags('');
      }
    },
    onError: async (e) => {
      if (e instanceof HttpError && e.status === 412) {
        setError('Someone else saved this person since you opened it. The form now shows the current values.');
        await reloadEditing();
        return;
      }
      setError(
        e instanceof HttpError && e.status === 409
          ? 'That name is already in use on the sheet.'
          : e instanceof HttpError && e.status === 422
            ? 'That contact is already in use on the sheet.'
            : 'The person could not be saved.',
      );
    },
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!name.trim()) {
      setError('A person needs a name.');
      return;
    }
    if (terms.trim() !== '' && !/^\d{1,5}$/.test(terms.trim())) {
      const message = 'Terms must be a whole number of days, or blank for none.';
      if (editing) onRefusedEdit(message);
      else setError(message);
      return;
    }
    if (tags.trim().length > 1000) {
      const message = 'Tags have at most 1000 characters.';
      if (editing) onRefusedEdit(message);
      else setError(message);
      return;
    }
    save.mutate({ name, grade, gradeFrom: gradeFrom.trim(), terms, termsFrom: termsFrom.trim(), contact, tags });
  };

  return (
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
            setGrade(e.target.value);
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
        Grade from{' '}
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
        Terms from{' '}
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
          placeholder="Tags (comma separated)"
          value={tags}
          onChange={(e) => {
            setTags(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
        {editing ? 'Save' : 'Add person'}
      </button>
      {editing && (
        <>
          {' '}
          <button type="button" data-testid="person-form-cancel" onClick={onDone}>
            Cancel
          </button>
        </>
      )}
      {error && (
        <span data-testid="person-form-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

// The quick-add bar: a name and an amount make a DRAFT claim dated the sheet's today for the person
// going by that name; a name not on the sheet adds the person (grade A) first, in the same change.
function QuickAddBar({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');

  const add = useSingleMutation({
    mutationFn: (input: { name: string; amount: string }) => quickAdd(sheetId, input, user),
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: claimsKey(sheetId) }),
      ]);
      setName('');
      setAmount('');
    },
    onError: () => setError('The claim could not be quick-added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    if (!name.trim()) {
      setError('A quick-add needs a name.');
      return;
    }
    const a = amount.trim();
    if (!AMOUNT.test(a)) {
      setError('An amount is 0.00 or more, with up to two decimals.');
      return;
    }
    add.mutate({ name, amount: a });
  };

  return (
    <form onSubmit={submit} data-testid="quick-add">
      <input
        data-testid="quick-name"
        aria-label="Name"
        placeholder="Name"
        value={name}
        onChange={(e) => {
          setName(e.target.value);
          setError('');
        }}
      />{' '}
      <input
        data-testid="quick-amount"
        aria-label="Amount"
        placeholder="Amount"
        inputMode="decimal"
        value={amount}
        onChange={(e) => {
          setAmount(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="quick-submit" disabled={add.isPending}>
        Quick add
      </button>
      {error && (
        <span data-testid="quick-error" role="alert">
          {error}
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 10, Component: People });
