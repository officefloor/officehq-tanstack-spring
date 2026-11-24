import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from './session';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { peopleQuery } from '../people/people';
import { statementsQuery } from '../statements/statements';
import { claimsQuery } from '../claims/claims';
import { notesQuery } from '../notes/notes';
import { settingsQuery } from '../roles/roles';
import { ratesQuery } from '../rates/rates';

type SheetView = { id: string };

/** Choose a sheet by typing its id and loading it. A never-used id starts an empty sheet. */
export function SheetPicker() {
  const [user] = useCurrentUser();
  const [current, setCurrent] = useCurrentSheet();
  const [typed, setTyped] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  const load = useMutation({
    mutationFn: (id: string) => postJson<SheetView>('/api/sheets/load', { id, user }),
    onSuccess: async (sheet) => {
      // Loading a sheet (even the active one) re-reads everything kept under it from the store.
      await queryClient.resetQueries({ queryKey: ['sheet', sheet.id] });
      // Other sheets' data (read for the consolidated figures over a sheet's descendants) is
      // re-read from the store too: what is not on screen is dropped, the rest marked stale.
      const other = (q: { queryKey: readonly unknown[] }) => q.queryKey[0] === 'sheet' && q.queryKey[1] !== sheet.id;
      queryClient.removeQueries({ type: 'inactive', predicate: other });
      await queryClient.invalidateQueries({ predicate: other, refetchType: 'none' });
      // The sheet shows as active once its people, their statement figures and its claims are
      // read, so a row never shows a figure (or a claim's comments) it has not loaded yet; its notes
      // too, so the notes list on screen is the stored one from the start; and its settings, whose
      // roles decide which people the list shows, so the rows are there as soon as it is active;
      // and its rates, so the rate list (and each rate row's actions) is there from the start.
      await Promise.all([
        queryClient.prefetchQuery(peopleQuery(sheet.id)),
        queryClient.prefetchQuery(statementsQuery(sheet.id)),
        queryClient.prefetchQuery(claimsQuery(sheet.id)),
        queryClient.prefetchQuery(notesQuery(sheet.id)),
        queryClient.prefetchQuery(settingsQuery(sheet.id)),
        queryClient.prefetchQuery(ratesQuery(sheet.id)),
      ]);
      setCurrent(sheet.id);
    },
    onError: () => setError('That sheet could not be loaded.'),
  });

  const once = useSubmitOnce();
  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const id = typed.trim();
    if (id === '') {
      setError('Enter a sheet id to load.');
      return;
    }
    once(() => load.mutateAsync(id));
  };

  return (
    <section data-testid="sheet-picker">
      <form onSubmit={submit}>
        <label>
          Sheet id{' '}
          <input
            data-testid="sheet-id-input"
            value={typed}
            onChange={(e) => {
              setTyped(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
          Load
        </button>
      </form>
      <p>
        Active sheet: <strong data-testid="sheet-current-id">{current}</strong>
      </p>
      {error && (
        <p role="alert" data-testid="sheet-error">
          {error}
        </p>
      )}
    </section>
  );
}
