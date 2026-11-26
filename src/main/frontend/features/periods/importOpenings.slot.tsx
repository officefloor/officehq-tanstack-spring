import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Result = { added: number };

/**
 * The opening-balance paste: one line per opening, `name,period,amount` (a person by name or alias,
 * a period on the sheet, an amount of 0.00 or more with at most two decimals). Each line adds its
 * amount to the person's carried figure for the period. Every line is checked first; when any is
 * refused the box shows its error and nothing changes. Shows how many lines went through; the count
 * goes while the next press runs.
 */
function ImportOpenings({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const [paste, submit] = useSubmitOnce({
    mutationFn: (body: { text: string; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/openings/paste`, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <form
      data-testid="opening-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ text, user });
      }}
    >
      <h3>Paste opening balances</h3>
      <textarea
        data-testid="opening-import"
        rows={4}
        cols={60}
        placeholder="name,period,amount — one opening balance per line"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          paste.reset();
        }}
      />
      <br />
      <button type="submit" data-testid="opening-import-submit" disabled={paste.isPending}>
        Add opening balances
      </button>
      {paste.isSuccess && (
        <>
          {' '}Went through: <strong data-testid="opening-import-done">{paste.data.added}</strong>
        </>
      )}
      {paste.isError && (
        <p role="alert" data-testid="opening-error">
          Nothing was added: every line needs the name or alias of a person on the sheet, the name of a period on
          the sheet, and an amount of 0.00 or more with at most two decimals.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 7.5, Component: ImportOpenings });
