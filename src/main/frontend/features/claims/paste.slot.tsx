import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

type Result = { added: number };

// The paste box: lines of name,amount,date,note (the note may hold commas; a blank date is the
// sheet's today; the note may be absent), each a DRAFT claim for the named person, in order. Every
// line is checked first by the claim form's rules: one bad line refuses the paste and adds nothing.
// Shows how many were added; the count is cleared while a new press runs.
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
        Add pasted claims
      </button>
      {run.isSuccess && (
        <>
          {' '}Added: <strong data-testid="paste-added">{run.data.added}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="paste-error" role="alert">
          {' '}Nothing was added: every line needs a name on the sheet and an amount of up to two decimals, and
          may not be due inside a closed period or after the person's retirement; a reference (a note ending in
          " #reference") may not already be used on the sheet or twice in the paste.
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 17, Component: PasteClaims });
