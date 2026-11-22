import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { sheetKey } from '../session/session';

/**
 * The import box: lines of name,grade,terms,contact (terms and contact may be absent or blank)
 * each add a person, as the person form would. Every line is checked first, and a name or
 * contact repeated within the import is refused: if any line is refused, nothing is added.
 * Shows how many were added.
 */
function ImportPeople({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [added, setAdded] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setAdded(null);
    setError('');
  }, [sheet]);

  const importPeople = useMutation({
    onSettled: once.release,
    mutationFn: (body: string) =>
      postJson<{ added: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/import`, { user, text: body }),
    onSuccess: async (r) => {
      setAdded(r.added);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () =>
      setError(
        'Those people could not be imported: every line needs a free name, a grade A, B or C, terms of 0 to 9999 days or blank, and a free contact.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setAdded(null);
    setError('');
    if (text.trim() === '') {
      setError('Paste at least one line of name,grade,terms,contact.');
      return;
    }
    if (!once.take()) return;
    importPeople.mutate(text);
  };

  return (
    <form onSubmit={submit}>
      <textarea
        data-testid="import-people"
        placeholder="name,grade,terms,contact — one person per line"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="import-submit" disabled={importPeople.isPending}>
        Import people
      </button>
      {added !== null && (
        <>
          {' '}
          Added <span data-testid="import-added">{added}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="import-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = PeopleTools.fill({ order: 22, Component: ImportPeople });
