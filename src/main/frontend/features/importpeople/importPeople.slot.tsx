import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleKey } from '../people/people';

type Result = { added: number; updated: number };

/** An import box: lines of name,grade,terms,contact (the last two may be absent or blank), each
 *  adding a person as the person form would, or updating the person it names (by name or alias)
 *  as the edit form would. Every line is checked first; if any fails nothing is imported. Shows
 *  how many were added and how many updated. */
function ImportPeople({ sheetId, user }: { sheetId: string; user: string }) {
  const [text, setText] = useState('');
  const [result, setResult] = useState<Result | null>(null);
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (lines: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/people/import`, { user, text: lines }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: peopleKey(sheetId) });
      setResult(r);
    },
    onError: () => setError('The pasted people could not be imported; nothing was imported.'),
  });
  return (
    <section data-testid="import-box">
      <h2>Import people</h2>
      <textarea
        data-testid="import-people"
        aria-label="Import people (name,grade,terms,contact per line)"
        placeholder="name,grade,terms,contact"
        rows={4}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />
      <button
        type="button"
        data-testid="import-submit"
        disabled={run.isPending}
        onClick={() => {
          setError('');
          setResult(null);
          once(() => run.mutateAsync(text));
        }}
      >
        Import people
      </button>
      {' '}Added <span data-testid="import-added">{result?.added ?? ''}</span>
      {' '}Updated <span data-testid="import-updated">{result?.updated ?? ''}</span>
      {error && (
        <span role="alert" data-testid="import-error">
          {error}
        </span>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 11, Component: ImportPeople });
