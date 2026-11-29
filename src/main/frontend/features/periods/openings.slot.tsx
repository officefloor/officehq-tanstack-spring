import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

type Result = { done: number };

// The opening balance paste box: lines of name,period,amount (blank lines are skipped). Every line is checked first —
// a person on the sheet by name or alias, a period of the sheet, an amount of 0.00 or more with up to two decimals —
// and one bad line refuses the paste and sets nothing; otherwise each line adds its amount to the person's carried
// figure for the period. Shows how many lines went through; the count is cleared while a new press runs.
function ImportOpenings({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: string) => {
      if (body.trim() === '') return Promise.reject(new Error('empty'));
      return postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/periods/openings/import`, { text: body });
    },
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
      <h2>Opening balances</h2>
      <textarea
        data-testid="opening-import"
        placeholder="name,period,amount — one opening balance per line"
        rows={4}
        cols={50}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />{' '}
      <button type="submit" data-testid="opening-import-submit" disabled={run.isPending}>
        Paste openings
      </button>
      {run.isSuccess && (
        <>
          {' '}Done: <strong data-testid="opening-import-done">{run.data.done}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="opening-error" role="alert">
          {' '}Nothing was set: every line needs a person on the sheet (by name or alias), a period on the sheet, and
          an amount of 0.00 or more with up to two decimals.
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 6.1, Component: ImportOpenings });
