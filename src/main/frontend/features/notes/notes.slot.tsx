import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson, postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// The sheet's notes: a text (a blank one is refused) added by the signed-in user, stamped with the
// sheet's today. Listed newest first as "<date> <user>: <text>"; under an as-of date only the notes
// added while the sheet's today was on or before it (picked by the server).

type NoteRow = { id: number; date: string; by: string; text: string };

const notesKey = (sheet: string) => ['sheet', sheet, 'notes'] as const;

function Notes() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old error) for each sheet loaded
  return <NotesPanel key={sheet} />;
}

function NotesPanel() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  const notes = useQuery({
    queryKey: notesKey(sheet),
    queryFn: () => getJson<NoteRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/notes`),
    enabled: sheet !== '',
  });

  const add = useMutation({
    mutationFn: (t: string) => postJson<void>(`/api/sheets/${encodeURIComponent(sheet)}/notes`, { text: t, by: user }),
    onSuccess: async () => {
      setText('');
      await queryClient.invalidateQueries({ queryKey: notesKey(sheet) });
    },
  });
  const submitAdd = useSubmitOnce(add);

  if (!user || !sheet) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitAdd(text);
  };

  return (
    <section data-testid="notes">
      <h2>Notes</h2>
      <form onSubmit={submit}>
        <input
          data-testid="note-text"
          placeholder="Note"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            add.reset();
          }}
        />
        <button type="submit" data-testid="note-add" disabled={add.isPending}>
          Add note
        </button>
        {add.isError && <span data-testid="note-error">Enter a note that is not blank.</span>}
      </form>
      <ul>
        {(notes.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.date} ${n.by}: ${n.text}`}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 7.9, Component: Notes });
