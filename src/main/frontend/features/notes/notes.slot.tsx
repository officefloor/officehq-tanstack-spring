import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

/** A note on the sheet: the sheet's today when it was added (YYYY-MM-DD), who added it, and its text. */
export type Note = { id: number; date: string; user: string; text: string };

/** Under ['sheet', id], so loading the sheet (or setting an as-of date) re-reads it from the store. */
const notesKey = (sheet: string) => ['sheet', sheet, 'notes'] as const;

// The sheet's notes, newest first, and the entry that adds one (trimmed; a blank one is refused). As of a date, the
// list is the notes added while the sheet's today was on or before it (the server answers the read as of then).
function Notes({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const notes = useQuery({
    queryKey: notesKey(sheet),
    queryFn: () => getJson<Note[]>(`/api/sheets/${encodeURIComponent(sheet)}/notes`),
  });
  const [text, setText] = useState('');

  const submitOnce = useSubmitOnce();
  const add = useMutation({
    mutationFn: (t: string) => {
      if (t === '') return Promise.reject(new Error('note'));
      return postJson<Note>(`/api/sheets/${encodeURIComponent(sheet)}/notes`, { text: t });
    },
    onSuccess: async () => {
      setText('');
      await qc.invalidateQueries({ queryKey: notesKey(sheet) });
    },
  });

  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <ul data-testid="note-list">
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">{`${n.date} ${n.user}: ${n.text}`}</li>
        ))}
      </ul>
      <form
        data-testid="note-form"
        onSubmit={(e) => {
          e.preventDefault();
          submitOnce(() => {
            add.reset();
            return add.mutateAsync(text.trim());
          });
        }}
      >
        <input
          data-testid="note-text"
          placeholder="Note"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            add.reset();
          }}
        />{' '}
        <button type="submit" data-testid="note-add" disabled={add.isPending}>
          Add note
        </button>
        {add.isError && (
          <span data-testid="note-error" role="alert">
            {' '}Enter a note; you need to be able to change this sheet.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 6.7, Component: Notes });
