import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';

type Result = { added: number };

// The paste box: lines of name,amount,date,note (the note may hold commas; a blank date takes the
// sheet's entry date (else its today); the note may be absent; a note ending in " #<reference>" gives the claim that reference) each add a claim for the named person and open it, in order;
// a line matching (person, date, note) a DRAFT the person had before the paste updates and opens that
// DRAFT instead. If any line is refused (the claim form's rules, or anything the open button would
// refuse) nothing changes and the box shows an error. Shows how many lines went through; the count is
// gone while the next paste runs.
function PasteClaims() {
  const [sheet] = useCurrentSheet();
  // a fresh box (nothing typed, no old count or error) for each sheet loaded
  return <PasteBox key={sheet} />;
}

function PasteBox() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  const paste = useMutation({
    mutationFn: (t: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/paste-claims`, { text: t, by: user }),
    // the count shows as soon as the paste answers; the sheet's rows are re-read behind it
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(paste);

  if (!user || !sheet) return null;

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(text);
  };

  return (
    <form onSubmit={onSubmit} data-testid="paste">
      <textarea
        data-testid="paste-claims"
        placeholder="name,amount,date,note — one claim per line"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          if (paste.isError) paste.reset();
        }}
      />
      <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
        Paste claims
      </button>
      {paste.isSuccess && (
        <span>
          {' '}Went through: <strong data-testid="paste-added">{paste.data.added}</strong>
        </span>
      )}
      {paste.isError && (
        <span data-testid="paste-error">
          {' '}Each line needs a name on the sheet and an amount (up to two decimals), and must pass the
          claim form's rules and be openable; a line matching an existing claim needs a DRAFT to update;
          nothing was changed.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 9.5, Component: PasteClaims });
