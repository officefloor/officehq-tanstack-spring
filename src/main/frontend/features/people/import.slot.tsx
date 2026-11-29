import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';

type Result = { added: number; updated: number };

// The people import box: lines of name,grade,terms,contact (terms and contact may be absent or blank; a blank grade
// takes the sheet's default grade), each a
// person added as the person form would add them, in order; a line naming a person on the sheet (by name or alias)
// updates them as the person form would (grade from the sheet's today, terms and contact when given). Every line is checked first by the person form's rules
// (a name or contact given twice in the paste refuses it too): one bad line refuses the import and adds nothing.
// Shows how many were added and how many updated; the count is cleared while a new press runs.
function ImportPeople({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: string) => {
      if (body.trim() === '') return Promise.reject(new Error('empty'));
      return postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/import`, { text: body });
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
      <h2>Import people</h2>
      <textarea
        data-testid="import-people"
        placeholder="name,grade,terms,contact — one person per line"
        rows={4}
        cols={50}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          run.reset();
        }}
      />{' '}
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
        <span data-testid="import-error" role="alert">
          {' '}Nothing was imported: every line needs a name not given earlier in the paste (a name on
          this sheet updates that person; one on another sheet of the tree is refused), a grade of A, B or C, terms
          as a whole number of days or blank, and a contact not already in use.
        </span>
      )}
    </form>
  );
}

export const contribution = HomePage.fill({ order: 11, Component: ImportPeople });
