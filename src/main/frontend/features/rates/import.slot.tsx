import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { sheetData, useCurrentUser } from '../session/session';
import { Fig } from '../locale/Fig';

/** Import lines of grade,rate,from,to: every line set as the rate form would, all or none. */
function useImportRates(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) =>
      postJson<{ set: number }>(`/api/sheets/${encodeURIComponent(sheet)}/rates/import`, { user, text }),
    // new rates change the rates list and every due on the sheet
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** The rate import box: one rate per line as grade,rate,from,to (from and to may be absent or
 *  blank), with how many the last import set. */
function ImportRates({ sheet }: { sheet: string }) {
  const imp = useImportRates(sheet);
  const [text, setText] = useState('');
  return (
    <section>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          imp.reset();
          imp.mutate(text, { onSuccess: () => setText('') });
        }}
      >
        <label>
          Import rates (grade,rate,from,to per line)
          <br />
          <textarea
            data-testid="import-rates"
            rows={4}
            cols={50}
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              imp.reset();
            }}
          />
        </label>
        <br />
        <button type="submit" data-testid="import-rates-submit" disabled={imp.isPending}>
          Import rates
        </button>{' '}
        Set: <span data-testid="import-rates-set"><Fig>{imp.isSuccess ? String(imp.data.set) : ''}</Fig></span>
        {imp.isError && (
          <p data-testid="import-rates-error">
            Nothing was set: every line must be a rate the rate form would set (grade,rate,from,to — a grade A, B or C, a
            percent of 0.00 or more with up to two decimals, and from- and to-dates YYYY-MM-DD or blank, the to-date not
            before the from-date).
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 5.05, Component: ImportRates });
