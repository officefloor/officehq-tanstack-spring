import { useState } from 'react';
import { HttpError } from '../../api/http';
import { DATE } from '../claims/claims';
import { GRADES, type Person, useEditingPerson, usePeople, useSavePerson } from './people';

/** The status the server refuses an editor's save with when someone else saved the person since. */
const CHANGED_MEANWHILE = 412;

/** The person form: adds a person, or, when `editing` is given, saves that person's editor. */
export function PersonForm({ sheet, editing }: { sheet: string; editing?: Person }) {
  const [, setEditing] = useEditingPerson();
  const save = useSavePerson(sheet);
  const people = usePeople(sheet);
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState(editing?.grade ?? 'A');
  // the date the grade is recorded from: blank takes the sheet's today
  const [gradeFrom, setGradeFrom] = useState('');
  // The version of the person this editor loaded; kept until the editor is opened again.
  const [version] = useState(editing?.version);
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
  };
  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        if (name.trim() === '' || !DATE.test(gradeFrom.trim())) {
          setInvalid(true);
          return;
        }
        save.mutate(
          { id: editing?.id, version, name, grade, gradeFrom: gradeFrom.trim() },
          {
            onError: async (error) => {
              if (!editing || !(error instanceof HttpError) || error.status !== CHANGED_MEANWHILE) return;
              // Someone else saved this person: show what is stored now.
              const current = (await people.refetch()).data?.find((p) => p.id === editing.id);
              if (current) {
                setName(current.name);
                setGrade(current.grade);
              }
            },
            onSuccess: () => {
              if (editing) {
                setEditing(undefined);
              } else {
                setName('');
                setGrade('A');
                setGradeFrom('');
              }
            },
          },
        );
      }}
    >
      <label>
        Name{' '}
        <input
          data-testid="person-form-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            changed();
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
            changed();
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
          placeholder="YYYY-MM-DD"
          value={gradeFrom}
          onChange={(e) => {
            setGradeFrom(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
        {editing ? 'Save' : 'Add person'}
      </button>
      {editing && (
        <button type="button" data-testid="person-form-cancel" onClick={() => setEditing(undefined)}>
          Cancel
        </button>
      )}
      {(invalid || save.isError) && (
        <p data-testid="person-form-error">
          {invalid
            ? name.trim() === '' ? 'A name is required.' : 'The from-date must be YYYY-MM-DD, or blank for the sheet\'s today.'
            : save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : save.error instanceof HttpError && save.error.status === CHANGED_MEANWHILE
                ? 'Someone else has saved this person since you opened the editor; it now shows their values. Open the editor again to change them.'
                : 'Could not save the person.'}
        </p>
      )}
    </form>
  );
}
