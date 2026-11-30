import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useCurrentUser } from '../session/session';
import { Fig } from '../locale/Fig';

/** Import opening balances: lines of name,period,amount, each added to the person's carried figure
 *  for the period; all or none. */
function useImportOpenings(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) =>
      postJson<{ imported: number }>(`/api/sheets/${encodeURIComponent(sheet)}/openings/import`, { user, text }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['openings', sheet] }),
        client.invalidateQueries({ queryKey: ['periods', sheet] }),
      ]),
  });
}

/** The opening-balances box: one line per opening balance as name,period,amount, with how many
 *  lines the last import put through. */
function ImportOpenings({ sheet }: { sheet: string }) {
  const imp = useImportOpenings(sheet);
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
          Opening balances (name,period,amount per line)
          <br />
          <textarea
            data-testid="opening-import"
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
        <button type="submit" data-testid="opening-import-submit" disabled={imp.isPending}>
          Import opening balances
        </button>{' '}
        Imported: <span data-testid="opening-import-done"><Fig>{imp.isSuccess ? String(imp.data.imported) : ''}</Fig></span>
        {imp.isError && (
          <p data-testid="opening-error">
            Nothing was imported: every line must name a person on the sheet (by name or alias), a period
            on the sheet and an amount of 0.00 or more with two decimals.
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 13, Component: ImportOpenings });
