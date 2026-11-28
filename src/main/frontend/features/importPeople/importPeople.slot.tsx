import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';

type Result = { added: number; updated: number };

// The people import box: lines of name,grade,terms,contact (terms and contact may be absent or
// blank; a blank grade is the sheet's default grade) are applied in order, as the person form would: a line naming a person on the sheet (by name
// or alias) updates them (grade from the sheet's today; terms and contact when given), any other adds. Every line is checked with the person
// form's rules first (a name or contact repeated within the paste is refused too); if any line fails
// nothing is added and the box shows an error. Shows how many were added and updated; the count is gone while the
// next import runs.
function ImportPeople() {
  const [sheet] = useCurrentSheet();
  // a fresh box (nothing typed, no old count or error) for each sheet loaded
  return <ImportBox key={sheet} />;
}

function ImportBox() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  const importing = useMutation({
    mutationFn: (t: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/import-people`, { text: t, by: user }),
    // the count shows as soon as the import answers; the sheet's rows are re-read behind it
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(importing);

  if (!user || !sheet) return null;

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(text);
  };

  return (
    <form onSubmit={onSubmit} data-testid="import">
      <textarea
        data-testid="import-people"
        placeholder="name,grade,terms,contact — one person per line"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          if (importing.isError) importing.reset();
        }}
      />
      <button type="submit" data-testid="import-submit" disabled={importing.isPending}>
        Import people
      </button>
      {importing.isSuccess && (
        <span>
          {' '}Added <strong data-testid="import-added">{importing.data.added}</strong>, updated{' '}
          <strong data-testid="import-updated">{importing.data.updated}</strong>
        </span>
      )}
      {importing.isError && (
        <span data-testid="import-error">
          {' '}Each line needs a name and contact not in use (nor repeated in the paste), a grade of A, B
          or C (or blank for the sheet's default grade), and terms of 0 to 36500 days or blank; nothing was imported.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 9.6, Component: ImportPeople });
