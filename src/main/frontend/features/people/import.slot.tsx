import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';

type ImportResult = { added: number; updated: number };

// The import box: lines of `name,grade,terms,contact` each add a person, in order, as the person
// form would (terms and contact may be absent or blank); a line naming someone on the sheet (by name
// or alias) updates them instead, as the person form's edit would. The server checks every line by the person
// form's rules first, and a name or contact repeated within the paste: one refused line refuses the
// import, and nothing is added. The counts of people added and updated show once it is done, and goes while the
// next import runs.
function ImportPeople({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const queryClient = useQueryClient();
  const run = useSingleFlightMutation({
    mutationFn: (t: string) =>
      postJson<ImportResult>(`/api/sheets/${encodeURIComponent(sheetId)}/import-people`, { text: t, user }),
    onSuccess: () => setText(''),
    // Not awaited: the count shows as soon as the import answers.
    onSettled: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });

  return (
    <section data-testid="import-box">
      <h2>Import people</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          run.reset();
          run.mutate(text);
        }}
      >
        <textarea
          data-testid="import-people"
          aria-label="People to import"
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
          Import
        </button>
      </form>
      {run.isSuccess && (
        <p>
          Added <span data-testid="import-added">{run.data.added}</span>, updated{' '}
          <span data-testid="import-updated">{run.data.updated}</span>.
        </p>
      )}
      {run.isError && (
        <p role="alert" data-testid="import-error">
          Nothing was imported: every line needs a name not repeated in the paste, a grade
          of A, B or C (blank: the default grade), terms (if any) as a whole number of days, and a contact (if any) not already in use.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.2, Component: ImportPeople });
