import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HttpError } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnCells, PersonColumnHeads } from '../../slots/defs/personColumns';
import { asNumber, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { GRADES, addPerson, peopleKey, updatePerson, usePeople } from './peopleQuery';
import type { Person, PersonInput } from './peopleQuery';
import { AMOUNT, claimsKey, quickAdd } from '../claims/claimsQuery';
import { useShowRetired } from '../retire/showRetired';

// The people on the sheet: a form that adds a person (or saves the one being edited — URL search
// param `editPerson`), and the list of everyone in the order they were added — retired people
// only while "show retired" is on.
function People() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const [editingId, setEditingId] = useSearchParam('editPerson', asNumber);
  const [showRetired] = useShowRetired();

  if (!user || !sheet.data) return null;

  const editing = people.data?.find((p) => p.id === editingId);

  return (
    <section data-testid="people">
      <h2>People</h2>
      <PersonForm
        key={editing ? `edit-${editing.id}` : 'add'}
        sheetId={sheetId}
        user={user}
        editing={editing}
        onDone={() => setEditingId(undefined)}
      />
      <QuickAddBar sheetId={sheetId} user={user} />
      {people.isError && <p role="alert">The people could not be loaded.</p>}
      <table>
        <thead>
          <tr>
            <th>Name</th>
            <th>Grade</th>
            <PersonColumnHeads.Slot />
            <th />
          </tr>
        </thead>
        <tbody>
          {(people.data ?? []).filter((p) => showRetired || !p.retired).map((p) => (
            <tr key={p.id} data-testid={`person-row-${p.id}`}>
              <td data-testid="person-name">{p.name}</td>
              <td data-testid="person-grade">{p.grade}</td>
              <PersonColumnCells.Slot person={p} sheetId={sheetId} user={user} />
              <td>
                <button type="button" data-testid={`person-edit-${p.id}`} onClick={() => setEditingId(p.id)}>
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
  onDone,
}: {
  sheetId: string;
  user: string;
  editing?: Person;
  onDone: () => void;
}) {
  const queryClient = useQueryClient();
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState(editing?.grade ?? 'A');
  // The date the grade applies from; blank takes the sheet's today.
  const [gradeFrom, setGradeFrom] = useState('');
  const [error, setError] = useState('');
  // The version of the person this editor loaded: the save is refused if someone saved it since.
  const [version, setVersion] = useState(editing?.version ?? 0);

  // Someone else saved the person meanwhile: re-read the sheet's people and show the current
  // values (and remember their version), so saving again from here works.
  const reloadEditing = async () => {
    if (!editing) return;
    await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
    const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editing.id);
    if (current) {
      setName(current.name);
      setGrade(current.grade);
      setVersion(current.version);
    }
  };

  const save = useSingleMutation({
    mutationFn: (input: PersonInput) =>
      editing ? updatePerson(sheetId, editing.id, version, input, user) : addPerson(sheetId, input, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      if (editing) {
        onDone();
      } else {
        setName('');
        setGrade('A');
        setGradeFrom('');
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
    save.mutate({ name, grade, gradeFrom: gradeFrom.trim() });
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
          {GRADES.map((g) => (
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
