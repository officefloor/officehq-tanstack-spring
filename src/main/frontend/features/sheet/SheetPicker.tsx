import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/useSession';

/** Choose a sheet by typing its id and loading it. Loading re-reads everything kept for it. */
export function SheetPicker() {
  const [user] = useCurrentUser();
  const [sheet, setSheet] = useCurrentSheet();
  const [id, setId] = useState('');
  const queryClient = useQueryClient();
  const [load, submit] = useSubmitOnce({
    mutationFn: (sheetId: string) => postJson<{ id: string }>('/api/sheets/load', { id: sheetId, user }),
    onSuccess: async (res) => {
      // Everything on screen for a sheet is re-read from the store when it is loaded.
      await queryClient.invalidateQueries({ queryKey: ['sheet', res.id] });
      setSheet(res.id);
    },
  });

  return (
    <form
      data-testid="sheet-form"
      onSubmit={(e) => {
        e.preventDefault();
        submit(id.trim());
      }}
    >
      <label>
        Sheet id{' '}
        <input
          data-testid="sheet-id-input"
          value={id}
          onChange={(e) => {
            setId(e.target.value);
            load.reset();
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
        Load
      </button>{' '}
      {sheet && (
        <span>
          Sheet: <strong data-testid="sheet-current-id">{sheet}</strong>
        </span>
      )}
      {load.isError && (
        <p role="alert" data-testid="sheet-load-error">
          A sheet id is letters, digits, '.', '_' or '-'.
        </p>
      )}
    </form>
  );
}
