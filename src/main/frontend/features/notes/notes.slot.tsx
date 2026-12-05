import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError } from '../../api/http';
import { useSingleMutation } from '../../query/useSingleMutation';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { addNote, notesKey, useNotes } from './notesQuery';

// The sheet's notes: a text entry that adds one (trimmed; blank is refused), and the list of them,
// newest first, each as "<sheet's today when added> <user>: <text>".
function Notes() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const notes = useNotes(sheetId, user, sheet.isSuccess);
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [error, setError] = useState('');

  const save = useSingleMutation({
    mutationFn: (t: string) => addNote(sheetId, t, user),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
      setText('');
    },
    onError: (e) =>
      setError(
        e instanceof HttpError && e.status === 403
          ? 'A viewer cannot add notes.'
          : e instanceof HttpError && e.status === 409
            ? 'The sheet cannot change now.'
            : e instanceof HttpError && (e.status === 400 || e.status === 422)
              ? 'A note needs some text.'
              : 'The note could not be added.',
      ),
  });

  if (!user || !sheet.data) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const t = text.trim();
    if (t === '') {
      setError('A note needs some text.');
      return;
    }
    save.mutate(t);
  };

  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <form onSubmit={submit}>
        <label>
          Note{' '}
          <input
            data-testid="note-text"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="note-add" disabled={save.isPending}>
          Add note
        </button>
        {error && (
          <span data-testid="note-error" role="alert">
            {error}
          </span>
        )}
      </form>
      {notes.isError && <p role="alert">The notes could not be loaded.</p>}
      <ul>
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.addedOn} ${n.addedBy}: ${n.text}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.65, Component: Notes });
