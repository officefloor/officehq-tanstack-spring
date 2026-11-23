import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { periodsKey } from '../periods/periods';

type Result = { imported: number };

/** An opening balance import box: lines of name,period,amount (a person by name or alias, a period on the sheet, an
 *  amount of two decimals, 0.00 or more), each adding to the person's carried figure for the period. Every line is
 *  checked first; if any fails nothing is added. Shows how many lines went through. */
function ImportOpenings({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [done, setDone] = useState<number | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (lines: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/openings/import`, { user, text: lines }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: periodsKey(sheetId) });
      setDone(r.imported);
    },
    onError: () => setError('The pasted opening balances could not be added; nothing was changed.'),
  });
  return (
    <section data-testid="opening-import-box">
      <h2>Import opening balances</h2>
      <textarea
        data-testid="opening-import"
        aria-label="Opening balances (name,period,amount per line)"
        placeholder="name,period,amount"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />
      <button
        type="button"
        data-testid="opening-import-submit"
        disabled={run.isPending}
        onClick={() => {
          setError('');
          setDone(null);
          once(() => run.mutateAsync(text));
        }}
      >
        Add opening balances
      </button>
      {' '}Added <span data-testid="opening-import-done">{done ?? ''}</span>
      {error && (
        <span role="alert" data-testid="opening-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 18, Component: ImportOpenings });
