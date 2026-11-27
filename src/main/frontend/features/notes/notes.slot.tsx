import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { notesKey, useNotes, type NoteView } from './useNotes';

// The sheet's notes, newest first, each shown as "<sheet's today when added> <user>: <text>", and an
// entry that adds one. A blank note (or one the user may not add) is refused, shown beside the entry.
function Notes({ sheetId, user }: { sheetId: string; user: string }) {
  const notes = useNotes(sheetId);
  const [text, setText] = useState('');
  const queryClient = useQueryClient();

  const add = useSingleFlightMutation({
    mutationFn: (t: string) => {
      if (t === '') return Promise.reject(new Error('blank note'));
      return postJson<NoteView>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`, { text: t, user });
    },
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
    },
  });

  return (
    <section data-testid="notes-panel">
      <h2>Notes</h2>
      <ul data-testid="note-list">
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.on} ${n.by}: ${n.text}`}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          add.reset();
          add.mutate(text.trim());
        }}
      >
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
          <span role="alert" data-testid="note-error">
            {' '}The note was not added: it needs a text, and you must be able to change the sheet.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.65, Component: Notes });
