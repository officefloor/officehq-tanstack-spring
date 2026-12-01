import { useGradeCodes } from '../grades/grades';
import { useState } from 'react';
import { HttpError } from '../../api/http';
import { DATE } from '../claims/claims';
import { type Person, useEditingPerson, usePeople, useSavePerson } from './people';

/** The status the server refuses an editor's save with when someone else saved the person since. */
const CHANGED_MEANWHILE = 412;

/** The status the server refuses a contact already given to someone else on the sheet with. */
const CONTACT_TAKEN = 422;
/** The status the server refuses a retired grade chosen for a person with. */
const GRADE_RETIRED = 410;

/** A person's own terms as entered: a whole number of days, or blank for none. */
const TERMS = /^\s*(\d{1,5})?\s*$/;

/** The person form: adds a person, or, when `editing` is given, saves that person's editor. An
 *  editor's save refused for what was entered closes the editor back to adding, reporting why
 *  through `onRefused`; the adding form shows that `refusal` until it is changed or submitted. */
export function PersonForm({ sheet, editing, refusal, onRefused }: { sheet: string; editing?: Person;
  refusal?: string; onRefused: (why: string | undefined) => void }) {
  const grades = useGradeCodes(sheet);
  const [, setEditing] = useEditingPerson();
  const save = useSavePerson(sheet);
  const people = usePeople(sheet);
  const [name, setName] = useState(editing?.name ?? '');
  const [grade, setGrade] = useState(editing?.grade ?? 'A');
  // the date the grade is recorded from: blank takes the sheet's today
  const [gradeFrom, setGradeFrom] = useState('');
  // the person's own terms in days: blank for none
  const [terms, setTerms] = useState(editing?.terms == null ? '' : String(editing.terms));
  // the terms the editor loaded (in force on the sheet's today): saved unchanged with no from-date, they are kept as they are
  const [loadedTerms, setLoadedTerms] = useState(editing?.terms == null ? '' : String(editing.terms));
  // the date the terms are recorded from: blank records them from the beginning of time
  const [termsFrom, setTermsFrom] = useState('');
  // the person's contact: blank for none
  const [contact, setContact] = useState(editing?.contact ?? '');
  // the person's tags, comma separated: blank for none
  const [tags, setTags] = useState((editing?.tags ?? []).join(', '));
  // The version of the person this editor loaded; kept until the editor is opened again.
  const [version] = useState(editing?.version);
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    save.reset();
    if (refusal !== undefined) onRefused(undefined);
  };
  const invalidWhy = () =>
    name.trim() === '' ? 'A name is required.'
      : !TERMS.test(terms) ? 'Terms must be a whole number of days, or blank for none.'
      : !DATE.test(gradeFrom.trim()) ? 'The from-date must be YYYY-MM-DD, or blank for the sheet\'s today.'
      : 'The terms from-date must be YYYY-MM-DD, or blank for the beginning of time.';
  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        changed();
        if (name.trim() === '' || !DATE.test(gradeFrom.trim()) || !TERMS.test(terms)
            || !DATE.test(termsFrom.trim())) {
          if (editing) {
            onRefused(invalidWhy());
            setEditing(undefined);
          } else {
            setInvalid(true);
          }
          return;
        }
        save.mutate(
          { id: editing?.id, version, name, grade, gradeFrom: gradeFrom.trim(),
            // an editor's save leaving the terms as loaded, with no from-date, keeps the person's terms
            terms: editing && termsFrom.trim() === '' && terms.trim() === loadedTerms.trim() ? undefined : terms.trim(),
            termsFrom: termsFrom.trim(), contact: contact.trim(), tags: tags.trim() },
          {
            onError: async (error) => {
              if (!editing || !(error instanceof HttpError) || error.status !== CHANGED_MEANWHILE) return;
              // Someone else saved this person: show what is stored now.
              const current = (await people.refetch()).data?.find((p) => p.id === editing.id);
              if (current) {
                setName(current.name);
                setGrade(current.grade);
                setTerms(current.terms == null ? '' : String(current.terms));
                setLoadedTerms(current.terms == null ? '' : String(current.terms));
                setTermsFrom('');
                setContact(current.contact ?? '');
                setTags((current.tags ?? []).join(', '));
              }
            },
            onSuccess: () => {
              if (editing) {
                setEditing(undefined);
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
          {grades.map((g) => (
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
      <label>
        Terms{' '}
        <input
          data-testid="person-form-terms"
          placeholder="days"
          value={terms}
          onChange={(e) => {
            setTerms(e.target.value);
            changed();
          }}
        />
      </label>{' '}
      <label>
        Terms from{' '}
        <input
          data-testid="person-form-terms-from"
          placeholder="YYYY-MM-DD"
          value={termsFrom}
          onChange={(e) => {
            setTermsFrom(e.target.value);
            changed();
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
            changed();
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
      {(invalid || save.isError || refusal !== undefined) && (
        <p data-testid="person-form-error">
          {invalid
            ? invalidWhy()
            : !save.isError
              ? refusal
              : save.error instanceof HttpError && save.error.status === 409
                ? 'That name is already in use on this sheet.'
                : save.error instanceof HttpError && save.error.status === CONTACT_TAKEN
                  ? 'That contact is already given to someone else on this sheet.'
                  : save.error instanceof HttpError && save.error.status === CHANGED_MEANWHILE
                    ? 'Someone else has saved this person since you opened the editor; it now shows their values. Open the editor again to change them.'
                    : save.error instanceof HttpError && save.error.status === GRADE_RETIRED
                      ? 'That grade is retired: it cannot be chosen.'
                      : 'Could not save the person.'}
        </p>
      )}
    </form>
  );
}
