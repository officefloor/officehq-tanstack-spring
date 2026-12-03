import { useState, type FormEvent } from 'react';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { SheetView } from '../../slots/defs/sheetView';
import { useAddNote, useNotes } from './useNotes';

/** The sheet's notes, newest first, and the entry that adds one. */
function Notes({ sheetId }: { sheetId: string }) {
  const notes = useNotes(sheetId).data ?? [];
  const add = useAddNote(sheetId);
  const submitOnce = useSubmitOnce(add);
  const [text, setText] = useState('');

  const submit = (e: FormEvent) => {
    e.preventDefault();
    add.reset();
    submitOnce(text, { onSuccess: () => setText('') });
  };

  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <form data-testid="note-form" onSubmit={submit}>
        <label>
          Note{' '}
          <input
            data-testid="note-text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              add.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="note-add" disabled={add.isPending}>
          Add note
        </button>
        {add.isError && (
          <p role="alert" data-testid="note-error">
            The note could not be added: it may not be blank.
          </p>
        )}
      </form>
      <ul data-testid="note-list">
        {notes.map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.day} ${n.user}: ${n.text}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetView.fill({ order: 6.65, Component: Notes });
