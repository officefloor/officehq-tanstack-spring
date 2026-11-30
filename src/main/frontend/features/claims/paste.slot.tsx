import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useCurrentUser } from '../session/session';
import { Fig } from '../locale/Fig';

/** Paste lines of name,amount,date,note: an OPEN claim per line (a matching DRAFT updated), all or none. */
function usePasteClaims(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) =>
      postJson<{ added: number }>(`/api/sheets/${encodeURIComponent(sheet)}/claims/paste`, { user, text }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['people', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** The paste box: one claim per line as name,amount,date,note (a blank date is the sheet's today,
 *  the note may hold commas or be absent), with how many lines the last paste put through. */
function PasteClaims({ sheet }: { sheet: string }) {
  const paste = usePasteClaims(sheet);
  const [text, setText] = useState('');
  return (
    <section>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          paste.reset();
          paste.mutate(text, { onSuccess: () => setText('') });
        }}
      >
        <label>
          Paste claims (name,amount,date,note per line)
          <br />
          <textarea
            data-testid="paste-claims"
            rows={4}
            cols={50}
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              paste.reset();
            }}
          />
        </label>
        <br />
        <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
          Add and open claims
        </button>{' '}
        Added: <span data-testid="paste-added"><Fig>{paste.isSuccess ? String(paste.data.added) : ''}</Fig></span>
        {paste.isError && (
          <p data-testid="paste-error">
            Nothing was added: every line must name a person on the sheet, be a claim the claim form
            would accept (name,amount,date,note) and one you may open; a line matching a claim by
            date and note must match a DRAFT.
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 12, Component: PasteClaims });
