import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { sheetKey } from '../session/session';

/**
 * The import box: lines of name,grade,terms,contact (a blank grade is the sheet's default grade;
 * terms and contact may be absent or blank)
 * each add a person, or update the person whose name or alias they match (grade from the sheet's
 * today; terms and contact when given), as the person form would. Every line is checked first, and
 * a name or contact repeated within the import is refused: if any line is refused, nothing is
 * imported. Shows how many were added and how many updated.
 */
function ImportPeople({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [result, setResult] = useState<{ added: number; updated: number } | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setResult(null);
    setError('');
  }, [sheet]);

  const importPeople = useMutation({
    onSettled: once.release,
    mutationFn: (body: string) =>
      postJson<{ added: number; updated: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/import`, { user, text: body }),
    onSuccess: async (r) => {
      setResult(r);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () =>
      setError(
        'Those people could not be imported: every line needs a name that is free or matches one person, a grade A, B or C (or blank for the default grade), terms of 0 to 9999 days or blank, and a free contact.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setResult(null);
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
      {result !== null && (
        <>
          {' '}
          Added <span data-testid="import-added">{result.added}</span>, updated{' '}
          <span data-testid="import-updated">{result.updated}</span>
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
