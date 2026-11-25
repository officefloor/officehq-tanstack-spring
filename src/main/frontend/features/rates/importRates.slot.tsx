import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Result = { set: number };

/**
 * The rate import box: one rate per line, `grade,rate,from,to` (the from- and to-dates may be absent
 * or blank). Every line is checked with the rate form's rules first: when any is refused, the box
 * shows its error and nothing is set; otherwise each line is set in order as the rate form would.
 * Shows how many were set; the count goes while the next press runs.
 */
function ImportRates({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const [imp, submit] = useSubmitOnce({
    mutationFn: (body: { text: string; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/import`, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <form
      data-testid="import-rates-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ text, user });
      }}
    >
      <h3>Import rates</h3>
      <textarea
        data-testid="import-rates"
        rows={4}
        cols={60}
        placeholder="grade,rate,from,to — one rate per line"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          imp.reset();
        }}
      />
      <br />
      <button type="submit" data-testid="import-rates-submit" disabled={imp.isPending}>
        Set rates
      </button>
      {imp.isSuccess && (
        <>
          {' '}Set: <strong data-testid="import-rates-set">{imp.data.set}</strong>
        </>
      )}
      {imp.isError && (
        <p role="alert" data-testid="import-rates-error">
          Nothing was set: every line needs a grade (A, B or C), a rate of 0.00 or more with at most two
          decimals, and optional valid from- and to-dates (yyyy-mm-dd), the to-date not before the from-date.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 5.5, Component: ImportRates });
