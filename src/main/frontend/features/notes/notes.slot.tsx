import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useSubmitOnce } from '../../api/once';
import { useCurrentUser } from '../session/session';
import { addNote, notesKey, useNotes } from './notes';

// The sheet's notes: a text entry and an add button, and the notes newest first as
// "<sheet's today when added> <user>: <text>". A blank note is refused, with the error beside the entry.
function Notes({ sheetId }: { sheetId: string }) {
  const [user] = useCurrentUser();
  const queryClient = useQueryClient();
  const notes = useNotes(sheetId).data ?? [];
  const [text, setText] = useState('');
  const submitOnce = useSubmitOnce();

  const save = useMutation({
    mutationFn: (t: string) => addNote(sheetId, t, user),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
    },
  });

  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <form
        data-testid="note-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            save.reset();
            return save.mutateAsync(text);
          });
        }}
      >
        <label>
          Note{' '}
          <input
            data-testid="note-text"
            type="text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              save.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="note-add" disabled={save.isPending}>
          Add note
        </button>
        {save.isError && (
          <span data-testid="note-error" role="alert">
            The note could not be added.
          </span>
        )}
      </form>
      <ul data-testid="note-list">
        {notes.map((n) => (
          <li key={n.id} data-testid="note-line">{`${n.on} ${n.by}: ${n.text}`}</li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 9.9, Component: Notes });
