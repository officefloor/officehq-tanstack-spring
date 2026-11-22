import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { PeopleTools } from '../../slots/defs/personRow';
import { sheetKey } from '../session/session';

/**
 * The opening balances box: lines of name,period,amount (a person on the sheet by name or alias, a
 * period on the sheet, an amount of two decimals, 0.00 or more). Every line is checked first: if any
 * is refused, nothing is set. Each line adds its amount to the person's carried figure for the
 * period. Shows how many lines went through.
 */
function ImportOpenings({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [done, setDone] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setDone(null);
    setError('');
  }, [sheet]);

  const importOpenings = useMutation({
    onSettled: once.release,
    mutationFn: (body: string) =>
      postJson<{ set: number }>(`/api/sheets/${encodeURIComponent(sheet)}/openings/import`, { user, text: body }),
    onSuccess: async (r) => {
      setDone(r.set);
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
    },
    onError: () =>
      setError(
        'Those opening balances could not be set: every line needs a person on the sheet (name or alias), a period on the sheet, and an amount of two decimals, 0.00 or more.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setDone(null);
    setError('');
    if (text.trim() === '') {
      setError('Paste at least one line of name,period,amount.');
      return;
    }
    if (!once.take()) return;
    importOpenings.mutate(text);
  };

  return (
    <form onSubmit={submit}>
      <textarea
        data-testid="opening-import"
        placeholder="name,period,amount — one opening balance per line"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="opening-import-submit" disabled={importOpenings.isPending}>
        Set opening balances
      </button>
      {done !== null && (
        <>
          {' '}
          Set <span data-testid="opening-import-done">{done}</span>
        </>
      )}
      {error && (
        <p role="alert" data-testid="opening-error">
          {error}
        </p>
      )}
    </form>
  );
}

export const contribution = PeopleTools.fill({ order: 22.5, Component: ImportOpenings });
