import { useState } from 'react';
import { HttpError } from '../../api/http';
import { GRADES, type Person, useEditingPerson, useSavePerson } from './people';

/** The person form: adds a person, or, when `editing` is given, saves that person's editor. */
export function PersonForm({ sheet, editing }: { sheet: string; editing?: Person }) {
  const [, setEditing] = useEditingPerson();
  const save = useSavePerson(sheet);
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState(editing?.grade ?? 'A');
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
        if (name.trim() === '') {
          setInvalid(true);
          return;
        }
        save.mutate(
          { id: editing?.id, name, grade },
          {
            onSuccess: () => {
              if (editing) {
                setEditing(undefined);
              } else {
                setName('');
                setGrade('A');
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
            ? 'A name is required.'
            : save.error instanceof HttpError && save.error.status === 409
              ? 'That name is already in use on this sheet.'
              : 'Could not save the person.'}
        </p>
      )}
    </form>
  );
}
