import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { postJson } from '../../api/http';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { sheetData, useCurrentUser } from '../session/session';

/** Import lines of name,grade,terms,contact: a person per line, all or none. */
function useImportPeople(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) =>
      postJson<{ added: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/import`, { user, text }),
    // new people change the people list and the sheet's figures
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** The import box: one person per line as name,grade,terms,contact (terms and contact may be absent
 *  or blank), with how many the last import added. */
function ImportPeople({ sheet }: { sheet: string }) {
  const imp = useImportPeople(sheet);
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
          Import people (name,grade,terms,contact per line)
          <br />
          <textarea
            data-testid="import-people"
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
        <button type="submit" data-testid="import-submit" disabled={imp.isPending}>
          Import people
        </button>{' '}
        Added: <span data-testid="import-added">{imp.isSuccess ? String(imp.data.added) : ''}</span>
        {imp.isError && (
          <p data-testid="import-error">
            Nothing was imported: every line must be a person the person form would add
            (name,grade,terms,contact), with no name or contact given twice.
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.2, Component: ImportPeople });
