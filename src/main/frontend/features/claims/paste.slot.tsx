import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

type Result = { added: number };

// The paste box: lines of name,amount,date,note (the note may hold commas; a blank date is the
// sheet's today; the note may be absent), each a claim for the named person, added and opened in
// order as the open button would. A line matching one of the person's claims (same date and note)
// updates that DRAFT and opens it instead. Every line is checked first by the claim form's rules:
// one bad line, or one the open button would refuse, refuses the paste and changes nothing.
// Shows how many lines went through; the count is cleared while a new press runs.
function PasteClaims({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: string) => {
      if (body.trim() === '') return Promise.reject(new Error('empty'));
      return postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/paste`, { text: body });
    },
    // the count shows as soon as the paste is done, before the claims re-read from the store reach the screen
    onSuccess: () => {
      setText('');
      void qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault();
        once(() => {
          run.reset();
          return run.mutateAsync(text);
        });
      }}
    >
      <h2>Paste claims</h2>
      <textarea
        data-testid="paste-claims"
        placeholder="name,amount,date,note — one claim per line"
        rows={4}
        cols={50}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />{' '}
      <button type="submit" data-testid="paste-submit" disabled={run.isPending}>
        Add and open pasted claims
      </button>
      {run.isSuccess && (
        <>
          {' '}Went through: <strong data-testid="paste-added">{run.data.added}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="paste-error" role="alert">
          {' '}Nothing was changed: every line needs a name on the sheet and an amount of up to two decimals, and
          may not be due inside a closed period or after the person's retirement; a reference (a note ending in
          " #reference") may not already be used on the sheet or twice in the paste; each claim must be one you
          may open (a note above the note threshold, within the period's cap); and a line matching a claim with
          the same date and note must match a DRAFT.
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 17, Component: PasteClaims });
