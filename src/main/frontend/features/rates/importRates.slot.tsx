import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/submitOnce';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { sheetKey } from '../session/session';
import { ratesPath } from './rates';

/**
 * The rate import box: lines of grade,rate,from,to (from and to may be absent or blank) each set a
 * grade's rate, in order, as the rate form would. Every line is checked first: if any is refused,
 * nothing is set. Shows how many were set.
 */
function ImportRates({ user, sheet }: { user: string; sheet: string }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [set, setSet] = useState<number | null>(null);
  const [error, setError] = useState('');
  const once = useSubmitOnce();

  useEffect(() => {
    setSet(null);
    setError('');
  }, [sheet]);

  const importRates = useMutation({
    onSettled: once.release,
    mutationFn: (body: string) => postJson<{ set: number }>(`${ratesPath(sheet)}/import`, { user, text: body }),
    onSuccess: async (r) => {
      await queryClient.invalidateQueries({ queryKey: sheetKey(sheet) });
      setSet(r.set);
    },
    onError: () =>
      setError(
        'Those rates could not be imported: every line needs a grade A, B or C, a rate of 0.00 or more with up to two decimals, and from- and to-dates as YYYY-MM-DD or blank, the to-date not before the from-date.',
      ),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setSet(null);
    setError('');
    if (text.trim() === '') {
      setError('Paste at least one line of grade,rate,from,to.');
      return;
    }
    if (!once.take()) return;
    importRates.mutate(text);
  };

  return (
    <section data-testid="import-rates-panel">
      <h2>Import rates</h2>
      <form onSubmit={submit}>
        <textarea
          data-testid="import-rates"
          placeholder="grade,rate,from,to — one rate per line"
          rows={3}
          value={text}
          onChange={(e) => {
            setText(e.target.value);
            setError('');
          }}
        />{' '}
        <button type="submit" data-testid="import-rates-submit" disabled={importRates.isPending}>
          Import rates
        </button>
        {set !== null && (
          <>
            {' '}
            Set <span data-testid="import-rates-set">{set}</span>
          </>
        )}
        {error && (
          <p role="alert" data-testid="import-rates-error">
            {error}
          </p>
        )}
      </form>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6, Component: ImportRates });
