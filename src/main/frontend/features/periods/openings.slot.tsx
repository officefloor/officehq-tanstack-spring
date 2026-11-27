import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';

type ImportResult = { done: number };

// The opening balances box: lines of `name,period,amount` (a person by name or alias, a period on the
// sheet, an amount of 0.00 or more with at most two decimals) each add the amount to the person's
// carried figure for the period. The server checks every line first: one refused line refuses the
// paste, and nothing is added. How many lines went through shows once it is done, and goes while the
// next paste runs.
function ImportOpenings({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const run = useSingleFlightMutation({
    mutationFn: (t: string) =>
      postJson<ImportResult>(`/api/sheets/${encodeURIComponent(sheetId)}/import-openings`, { text: t, user }),
    onSuccess: () => setText(''),
    // Not awaited: the count shows as soon as the paste answers.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="opening-import-box">
      <h2>Opening balances</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          run.reset();
          run.mutate(text);
        }}
      >
        <textarea
          data-testid="opening-import"
          aria-label="Opening balances to paste"
          placeholder="name,period,amount — one balance per line"
          rows={4}
          cols={50}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            run.reset();
          }}
        />{' '}
        <button type="submit" data-testid="opening-import-submit" disabled={run.isPending}>
          Paste
        </button>
      </form>
      {run.isSuccess && (
        <p>
          Added <span data-testid="opening-import-done">{run.data.done}</span> lines.
        </p>
      )}
      {run.isError && (
        <p role="alert" data-testid="opening-error">
          Nothing was added: every line needs a person on the sheet (by name or alias), a period on the
          sheet, and an amount of 0.00 or more with at most two decimals.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 7.5, Component: ImportOpenings });
