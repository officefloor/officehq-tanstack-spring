import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson, putJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { useSheetToday } from '../sheet/useSheet';
import { gradeOn, peopleKey, useGrades } from './usePeople';
import type { Grade, Person } from './usePeople';

/**
 * The person form: adds a person, or — given `editing` — saves that person's changes. Opening a
 * person's editor fills the form with their values (the form is keyed by who it edits) and
 * remembers the version of the person it loaded. When someone else has saved the person since,
 * the save is refused (412): the form shows its error and the person's current values, and holds
 * their current version, so the next save is judged against what is stored now.
 */
export function PersonForm({ sheetId, user, editing, onDone, onRefused, refusal, onClearRefusal }: {
  sheetId: string;
  user: string;
  editing?: Person;
  onDone: () => void;
  /** An edit refused for its values (not a stale version): the editor closes, handing on its message. */
  onRefused?: (message: string) => void;
  /** The message of the edit refused just before this add form opened; shown until the form changes. */
  refusal?: string | null;
  onClearRefusal?: () => void;
}) {
  const [name, setName] = useState(editing?.name ?? '');
  const today = useSheetToday(sheetId);
  const grades = useGrades(sheetId);
  // An editor opens on the grade the row shows: the one in force on the sheet's today.
  const [grade, setGrade] = useState<Grade>(editing ? gradeOn(editing, today) : 'A');
  // The date the grade is recorded from; blank takes the sheet's today. A save leaving the grade as
  // it is today, with this blank, records no grade. An add's grade applies from the beginning of time.
  const [gradeFrom, setGradeFrom] = useState('');
  // The person's own terms in business days; blank for none (their grade's or the sheet's terms apply).
  // An editor opens on the terms recorded from the beginning of time, which a save with no from-date
  // records (the row shows those in force on the sheet's today).
  const [terms, setTerms] = useState(firstTermsText(editing));
  // The date the terms are recorded from, keeping those already recorded; blank: the beginning of time.
  const [termsFrom, setTermsFrom] = useState('');
  // The person's contact; blank for none. Stored trimmed and lower-cased; one another person on the
  // sheet already has is refused (409).
  const [contact, setContact] = useState(editing?.contact ?? '');
  // The person's tags, comma separated; stored trimmed, lower-cased, repeats dropped and sorted.
  const [tags, setTags] = useState(editing?.tags?.join(', ') ?? '');
  const [version, setVersion] = useState(editing?.version);
  const queryClient = useQueryClient();
  const base = `/api/sheets/${encodeURIComponent(sheetId)}/people`;
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { name: string; grade: Grade; gradeFrom: string | null; terms: string | null; termsFrom: string | null; contact: string | null; tags: string; user: string }) =>
      editing
        ? putJson<Person>(`${base}/${editing.id}`, { ...body, version })
        : postJson<Person>(base, body),
    onError: async (error) => {
      if (!editing) return;
      if (!(error instanceof HttpError && error.status === 412)) {
        // A save refused for its values writes nothing; the editor closes and the add form shows why.
        onRefused?.(refusalMessage(error));
        return;
      }
      // Someone else saved this person: show what is stored now (the error shows once it is read).
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      const current = queryClient.getQueryData<Person[]>(peopleKey(sheetId))?.find((p) => p.id === editing.id);
      if (current) {
        setName(current.name);
        setGrade(gradeOn(current, today));
        setGradeFrom('');
        setTerms(firstTermsText(current));
        setTermsFrom('');
        setContact(current.contact ?? '');
        setTags(current.tags?.join(', ') ?? '');
        setVersion(current.version);
      }
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      if (editing) {
        onDone();
      } else {
        setName('');
        setGradeFrom('');
        setTerms('');
        setTermsFrom('');
        setContact('');
        setTags('');
      }
    },
  });

  return (
    <form
      data-testid="person-form"
      onSubmit={(e) => {
        e.preventDefault();
        onClearRefusal?.();
        // A blank name (400), one already in use on the sheet (409) or a save of a version someone
        // else has replaced (412) is refused by the server, which shows the form's error.
        submit({ name, grade, gradeFrom: gradeFrom.trim() === '' ? null : gradeFrom,
          terms: terms.trim() === '' ? null : terms.trim(),
          termsFrom: termsFrom.trim() === '' ? null : termsFrom,
          contact: contact.trim() === '' ? null : contact.trim(), tags, user });
      }}
    >
      <h3>{editing ? 'Edit person' : 'Add a person'}</h3>
      <label>
        Name{' '}
        <input
          data-testid="person-form-name"
          value={name}
          onChange={(e) => {
            setName(e.target.value);
            save.reset();
            onClearRefusal?.();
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
            onClearRefusal?.();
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
          type="date"
          data-testid="person-form-grade-from"
          value={gradeFrom}
          onChange={(e) => {
            setGradeFrom(e.target.value);
            save.reset();
            onClearRefusal?.();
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
            save.reset();
            onClearRefusal?.();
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
            save.reset();
            onClearRefusal?.();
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
            save.reset();
            onClearRefusal?.();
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
            save.reset();
            onClearRefusal?.();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="person-form-submit" disabled={save.isPending}>
        {editing ? 'Save' : 'Add'}
      </button>
      {editing && (
        <>
          {' '}
          <button type="button" data-testid="person-form-cancel" onClick={onDone}>
            Cancel
          </button>
        </>
      )}
      {(save.isError || (!save.isPending && refusal)) && (
        <p role="alert" data-testid="person-form-error">
          {save.isError ? refusalMessage(save.error) : refusal}
        </p>
      )}
    </form>
  );
}

/** The person's terms from the beginning of time, as the form shows them; blank for none. */
function firstTermsText(p?: Person): string {
  if (!p) return '';
  const first = p.firstTerms !== undefined ? p.firstTerms : p.terms;
  return first != null ? String(first) : '';
}

/** Why the server refused a save of the person form. */
function refusalMessage(error: unknown): string {
  if (error instanceof HttpError && error.status === 412) {
    return 'Someone else saved this person while you were editing. Their values are shown; save again to replace them.';
  }
  if (error instanceof HttpError && error.status === 409) return 'That name or contact is already in use on this sheet.';
  return 'A person needs a name, and terms (when given) must be a whole number of days.';
}
