import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { notesKey, notesPath, useNotes } from './notes';
import type { Note } from './notes';

/** The sheet's notes, newest first, and a form to add one. */
function Notes({ user, sheet }: { user: string; sheet: string }) {
  const notes = useNotes(sheet);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [error, setError] = useState('');

  const once = useSubmitOnce();
  const add = useMutation({
    onSettled: once.release,
    mutationFn: (t: string) => postJson<Note[]>(notesPath(sheet), { user, text: t }),
    onSuccess: (saved) => {
      queryClient.setQueryData(notesKey(sheet), saved);
      setText('');
    },
    onError: () => setError('That note could not be added.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const t = text.trim();
    if (t === '') {
      setError('Type a note.');
      return;
    }
    if (!once.take()) return;
    add.mutate(t);
  };

  return (
    <section data-testid="notes-panel">
      <h2>Notes</h2>
      <form onSubmit={submit}>
        <input
          data-testid="note-text"
          placeholder="Note"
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
          <p role="alert" data-testid="note-error">
            {error}
          </p>
        )}
      </form>
      <ul>
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.addedOn} ${n.user}: ${n.text}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.9, Component: Notes });
