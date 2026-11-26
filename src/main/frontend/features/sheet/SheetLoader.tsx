import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/useSession';

// Choose a sheet by typing its id and loading it. A sheet never loaded before starts empty.
// Loading (even the same id again) re-reads everything kept for the sheet from the store.
export function SheetLoader() {
  const [user] = useCurrentUser();
  const [sheet, setSheet] = useCurrentSheet();
  const [id, setId] = useState('');
  const queryClient = useQueryClient();
  const load = useMutation({
    mutationFn: (sheetId: string) => postJson<{ id: string }>('/api/sheets/load', { id: sheetId, user }),
    onSuccess: async (res) => {
      setSheet(res.id);
      await queryClient.invalidateQueries({ queryKey: ['sheet', res.id] });
    },
  });

  return (
    <section data-testid="sheet-chooser">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          load.reset();
          load.mutate(id.trim());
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
        </button>
      </form>
      <p>
        Sheet: <strong data-testid="sheet-current-id">{sheet}</strong>
      </p>
      {load.isError && (
        <p role="alert" data-testid="sheet-error">
          Could not load that sheet.
        </p>
      )}
    </section>
  );
}
