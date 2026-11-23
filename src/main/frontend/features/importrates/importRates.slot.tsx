import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { ratesKey } from '../rates/rates';

type Result = { set: number };

/** A rate import box: lines of grade,rate,from,to (the last two may be absent or blank), each set
 *  exactly as the rate form would set it. Every line is checked first; if any fails nothing is set.
 *  Shows how many were set. */
function ImportRates({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (lines: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/import`, { user, text: lines }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: ratesKey(sheetId) });
      setResult(r);
    },
    onError: () => setError('The pasted rates could not be set; nothing was set.'),
  });
  return (
    <section data-testid="import-rates-box">
      <h2>Import rates</h2>
      <textarea
        data-testid="import-rates"
        aria-label="Import rates (grade,rate,from,to per line)"
        placeholder="grade,rate,from,to"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />
      <button
        type="button"
        data-testid="import-rates-submit"
        disabled={run.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          once(() => run.mutateAsync(text));
        }}
      >
        Import rates
      </button>
      {' '}Set <span data-testid="import-rates-set">{result?.set ?? ''}</span>
      {error && (
        <span role="alert" data-testid="import-rates-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 5.5, Component: ImportRates });
