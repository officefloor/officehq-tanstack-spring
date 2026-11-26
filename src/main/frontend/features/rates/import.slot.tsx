import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';

type ImportResult = { set: number };

// The rate import box: lines of `grade,rate,from,to` (from and to may be absent or blank) each set a
// rate, in order, as the rate form would. The server checks every line by the rate form's rules
// first: one refused line refuses the import, and nothing is set. How many were set shows once it is
// done, and goes while the next import runs.
function ImportRates({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const run = useSingleFlightMutation({
    mutationFn: (t: string) =>
      postJson<ImportResult>(`/api/sheets/${encodeURIComponent(sheetId)}/import-rates`, { text: t, user }),
    onSuccess: () => setText(''),
    // Not awaited: the count shows as soon as the import answers.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="import-rates-box">
      <h2>Import rates</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          run.reset();
          run.mutate(text);
        }}
      >
        <textarea
          data-testid="import-rates"
          aria-label="Rates to import"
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
          Import
        </button>
      </form>
      {run.isSuccess && (
        <p>
          Set <span data-testid="import-rates-set">{run.data.set}</span> rates.
        </p>
      )}
      {run.isError && (
        <p role="alert" data-testid="import-rates-error">
          Nothing was set: every line needs a grade of A, B or C, a rate of 0.00 or more with at most
          two decimals, and dates (if any) as YYYY-MM-DD with the to-date not before the from-date.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.5, Component: ImportRates });
