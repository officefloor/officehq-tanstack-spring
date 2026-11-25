import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Result = { added: number };

/**
 * The paste box: one claim per line, `name,amount,date,note` (a blank date is the sheet's entry date, else its today,
 * the note may be absent and may hold commas). Each line adds a claim, in order, to the person of
 * that name and opens it as the open button would; a line matching one of their DRAFT claims (same
 * date and note) updates that claim's amount and opens it instead. When any line, or any open, is
 * refused, the box shows its error and nothing changes. Shows how many lines went through; the count
 * goes while the next press runs.
 */
function PasteClaims({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const [paste, submit] = useSubmitOnce({
    mutationFn: (body: { text: string; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/claims/paste`, body),
    // The count shows as soon as the paste is answered; the rows it added follow once re-read.
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <form
      data-testid="paste-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ text, user });
      }}
    >
      <h3>Paste claims</h3>
      <textarea
        data-testid="paste-claims"
        rows={4}
        cols={60}
        placeholder="name,amount,date,note — one claim per line"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          paste.reset();
        }}
      />
      <br />
      <button type="submit" data-testid="paste-submit" disabled={paste.isPending}>
        Add and open claims
      </button>
      {paste.isSuccess && (
        <>
          {' '}Went through: <strong data-testid="paste-added">{paste.data.added}</strong>
        </>
      )}
      {paste.isError && (
        <p role="alert" data-testid="paste-error">
          Nothing was added: every line needs the name of a person on the sheet and an amount of 0.00 or more
          with at most two decimals, a date (yyyy-mm-dd, or blank for today) outside a closed period and not
          after the person's retirement, and a reference (a trailing " #ref" on the note) not already used on the sheet;
          each claim must also be one you may open (a note where one is required, within its period's cap), and a
          line matching an existing claim's date and note must match a DRAFT.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 23, Component: PasteClaims });
