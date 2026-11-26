import { useState } from 'react';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

/** One of the sheet's notes: the sheet's today when it was added, who added it, and its text. */
export type NoteEntry = { id: number; addedOn: string; addedBy: string; text: string };

export const notesKey = (sheetId: string) => ['sheet', sheetId, 'notes'] as const;

/**
 * The sheet's notes, newest first, each shown as "<today when added> <user>: <text>", and the entry
 * that adds one. A blank note (400) or a user who may not edit is refused with the error beside the
 * entry, which goes as soon as the entry is changed or submitted again.
 */
function Notes({ sheetId, user }: { sheetId: string; user: string }) {
  const list = useQuery({
    queryKey: notesKey(sheetId),
    queryFn: () => getJson<NoteEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`),
  });
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const [save, submit] = useSubmitOnce({
    mutationFn: (body: { text: string; user: string }) =>
      postJson<NoteEntry>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`, body),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
      setText('');
    },
  });

  return (
    <section>
      <h2>Notes</h2>
      <ul>
        {(list.data ?? []).map((n) => (
          <li key={n.id} data-testid="note-line">
            {`${n.addedOn} ${n.addedBy}: ${n.text}`}
          </li>
        ))}
      </ul>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          submit({ text, user });
        }}
      >
        <input
          type="text"
          data-testid="note-text"
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            save.reset();
          }}
        />{' '}
        <button type="submit" data-testid="note-add" disabled={save.isPending}>
          Add note
        </button>
        {save.isError && (
          <span role="alert" data-testid="note-error">
            {' '}
            The note could not be added.
          </span>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 24, Component: Notes });
