import { useState } from 'react';
import type { FormEvent } from 'react';
import { useSubmitOnce } from '../../api/submitOnce';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { sheetKey, useCurrentSheet } from './session';

type SheetView = { id: string };

/** Choose a sheet by typing its id and loading it; a never-used id starts an empty sheet. */
export function SheetPicker({ user }: { user: string }) {
  const [sheet, setSheet] = useCurrentSheet();
  const [id, setId] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();
  // The sheet named as active: set once its panels have read it from the store.
  const [shown, setShown] = useState<string | undefined>(sheet);

  /** Resolves once the sheet's panels have mounted and none of their reads is still running. */
  const settled = (sheetId: string) =>
    new Promise<void>((resolve) => {
      const started = Date.now();
      const check = () => {
        const busy = queryClient.isFetching({ queryKey: sheetKey(sheetId) }) > 0;
        const mounted = queryClient.getQueryCache().findAll({ queryKey: sheetKey(sheetId) }).length > 0;
        if ((!busy && mounted) || Date.now() - started > 20000) resolve();
        else setTimeout(check, 20);
      };
      setTimeout(check, 20);
    });

  const once = useSubmitOnce();
  const load = useMutation({
    onSettled: once.release,
    mutationFn: (sheetId: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/load`, { user }),
    onSuccess: async (loaded) => {
      // Re-read everything held for the sheet from the store: drop what is cached, so no panel
      // shows an earlier read of it, and name the sheet as active only once its panels have read it.
      setShown(undefined);
      await queryClient.cancelQueries({ queryKey: sheetKey(loaded.id) });
      queryClient.removeQueries({ queryKey: sheetKey(loaded.id) });
      setSheet(loaded.id);
      await settled(loaded.id);
      setShown(loaded.id);
    },
    onError: () => setError('That sheet could not be loaded.'),
  });

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const trimmed = id.trim();
    setError('');
    if (!trimmed) {
      setError('Type a sheet id to load.');
      return;
    }
    if (!once.take()) return;
    load.mutate(trimmed);
  };

  return (
    <form onSubmit={submit} data-testid="sheet-form">
      <label>
        Sheet{' '}
        <input
          data-testid="sheet-id-input"
          value={id}
          onChange={(e) => {
            setId(e.target.value);
            setError('');
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
        Load
      </button>{' '}
      {sheet && shown === sheet && (
        <span>
          Active sheet: <strong data-testid="sheet-current-id">{sheet}</strong>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="sheet-error">
          {error}
        </p>
      )}
    </form>
  );
}
