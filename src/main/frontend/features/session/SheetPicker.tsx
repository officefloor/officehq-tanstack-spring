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

  const once = useSubmitOnce();
  const load = useMutation({
    onSettled: once.release,
    mutationFn: (sheetId: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}/load`, { user }),
    onSuccess: async (loaded) => {
      // Re-read everything held for the sheet from the store.
      await queryClient.invalidateQueries({ queryKey: sheetKey(loaded.id) });
      setSheet(loaded.id);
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
      {sheet && (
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
