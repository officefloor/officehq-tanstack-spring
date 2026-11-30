import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useAddNote, useNotes } from './notes';

/** The sheet's notes, newest first, and the entry to add one. */
function Notes({ sheet }: { sheet: string }) {
  const notes = useNotes(sheet);
  const add = useAddNote(sheet);
  const [text, setText] = useState('');
  const [blank, setBlank] = useState(false);
  const changed = () => {
    setBlank(false);
    add.reset();
  };
  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <form
        data-testid="note-form"
        onSubmit={(e) => {
          e.preventDefault();
          changed();
          const value = text.trim();
          if (value === '') {
            setBlank(true);
            return;
          }
          add.mutate(value, { onSuccess: () => setText('') });
        }}
      >
        <label>
          Note{' '}
          <input
            data-testid="note-text"
            size={40}
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              changed();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="note-add" disabled={add.isPending}>
          Add note
        </button>
        {(blank || add.isError) && (
          <p data-testid="note-error">{blank ? 'A note cannot be blank.' : 'Could not add the note.'}</p>
        )}
      </form>
      {notes.isError && <p data-testid="notes-error">Could not load the notes.</p>}
      <ul data-testid="notes-list">
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.addedOn} ${n.user}: ${n.text}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.65, Component: Notes });
