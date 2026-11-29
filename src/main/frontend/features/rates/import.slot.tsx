import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

type Result = { set: number };

// The rate import box: lines of grade,rate,from,to (from and to may be absent or blank; blank lines are skipped).
// Every line is checked first by the rate form's rules: one bad line refuses the import and sets nothing; otherwise
// each line is set in order as the rate form would set it. Shows how many were set; the count is cleared while a new
// press runs.
function ImportRates({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: string) => {
      if (body.trim() === '') return Promise.reject(new Error('empty'));
      return postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/rates/import`, { text: body });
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
      <h2>Import rates</h2>
      <textarea
        data-testid="import-rates"
        placeholder="grade,rate,from,to — one rate per line"
        rows={4}
        cols={50}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />{' '}
      <button type="submit" data-testid="import-rates-submit" disabled={run.isPending}>
        Import rates
      </button>
      {run.isSuccess && (
        <>
          {' '}Set: <strong data-testid="import-rates-set">{run.data.set}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="import-rates-error" role="alert">
          {' '}Nothing was set: every line needs a grade of A, B or C, a rate of 0.00 or more with up to two
          decimals, and from- and to-dates as YYYY-MM-DD or blank (a to-date not before the from-date).
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 6, Component: ImportRates });
