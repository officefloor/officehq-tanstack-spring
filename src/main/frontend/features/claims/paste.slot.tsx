import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';

type PasteResult = { added: number };

// The paste box: lines of `name,amount,date,note` each add a claim, in order, for the person
// of that name on the sheet (matched ignoring case and surrounding spaces), and open it as the open
// button would. A line whose person, date and note match one of their claims from before the paste
// edits that DRAFT to its amount and opens it instead (a match that is no DRAFT refuses the paste).
// The date may be blank (the sheet's today); the note may hold commas, or be absent. A note ending
// in ` #<reference>` gives the claim that external reference instead. One refused line, or one
// refused open, refuses the paste, and nothing changes. The count of lines that went through
// shows once it is done, and goes while the next paste runs.
function PasteClaims({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const paste = useSingleFlightMutation({
    mutationFn: (t: string) =>
      postJson<PasteResult>(`/api/sheets/${encodeURIComponent(sheetId)}/paste-claims`, { text: t, user }),
    onSuccess: () => setText(''),
    // Not awaited: the count shows as soon as the paste answers, no later than the rows it added.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="paste-box">
      <h2>Paste claims</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          paste.reset();
          paste.mutate(text);
        }}
      >
        <textarea
          data-testid="paste-claims"
          aria-label="Claims to paste"
          placeholder="name,amount,date,note — one claim per line"
          rows={4}
          cols={50}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            paste.reset();
          }}
        />{' '}
        <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
          Paste
        </button>
      </form>
      {paste.isSuccess && (
        <p>
          Lines pasted and opened: <span data-testid="paste-added">{paste.data.added}</span>.
        </p>
      )}
      {paste.isError && (
        <p role="alert" data-testid="paste-error">
          Nothing was pasted: every line needs a name on the sheet, an amount of 0.00 or more with up to
          two decimals, and a date (or blank) whose due-by falls in no closed period, on which the person has not retired;
          each claim must be one you may open (a note where one is needed, within its period's cap), and a line
          matching an earlier claim must match a DRAFT.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 13, Component: PasteClaims });
