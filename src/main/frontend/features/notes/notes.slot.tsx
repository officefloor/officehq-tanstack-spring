import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { notesKey, useNotes } from './notes';
import type { Note } from './notes';

/** The sheet's notes, newest first, and the entry that adds one; a blank note is refused. */
function Notes({ sheetId, user }: { sheetId: string; user: string }) {
  const query = useNotes(sheetId);
  const notes = query.data ?? [];
  const [text, setText] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();

  const add = useMutation({
    mutationFn: (t: string) =>
      postJson<Note>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`, { user, text: t }),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
    },
    onError: () => setError('That note could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const t = text.trim();
    if (t === '') {
      setError('Enter the note text.');
      return;
    }
    once(() => add.mutateAsync(t));
  };

  // The entry shows only once the list has loaded, so a count taken before adding is the real one.
  if (!query.data) return null;

  return (
    <section data-testid="notes-panel">
      <h2>Notes</h2>
      <ul>
        {notes.map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.date} ${n.user}: ${n.text}`}
          </li>
        ))}
      </ul>
      <form onSubmit={submit}>
        <input
          data-testid="note-text"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="note-add" disabled={add.isPending}>
          Add note
        </button>
        {error && (
          <span role="alert" data-testid="note-error">
            {error}
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 7.5, Component: Notes });
