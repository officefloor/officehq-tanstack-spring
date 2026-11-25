import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Result = { added: number; updated: number };

/**
 * The import box: one person per line, `name,grade,terms,contact` (terms and contact may be absent
 * or blank). Every line is checked with the person form's rules first: when any line is refused,
 * the box shows its error and nothing is imported. Otherwise each line is applied in order, as the
 * form would: a line naming a person on the sheet (by name or alias) updates them, any other adds
 * one. Shows how many were added and updated; the counts go while the next press runs.
 */
function ImportPeople({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const [run, submit] = useSubmitOnce({
    mutationFn: (body: { text: string; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/import`, body),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <form
      data-testid="import-box"
      onSubmit={(e) => {
        e.preventDefault();
        submit({ text, user });
      }}
    >
      <h3>Import people</h3>
      <textarea
        data-testid="import-people"
        rows={4}
        cols={60}
        placeholder="name,grade,terms,contact — one person per line"
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />
      <br />
      <button type="submit" data-testid="import-submit" disabled={run.isPending}>
        Import people
      </button>
      {run.isSuccess && (
        <>
          {' '}Added: <strong data-testid="import-added">{run.data.added}</strong>
          {' '}Updated: <strong data-testid="import-updated">{run.data.updated}</strong>
        </>
      )}
      {run.isError && (
        <p role="alert" data-testid="import-error">
          Nothing was imported: every line needs a name (not
          repeated in the import; one already on the sheet, by name or alias, updates that person), a grade of A, B or C, terms (if any) as a whole number of days, and a contact
          (if any) not already used on the sheet or repeated in the import.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 12, Component: ImportPeople });
