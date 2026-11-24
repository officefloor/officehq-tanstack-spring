import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeTop } from '../../slots/defs/homeTop';
import { useCurrentUser } from '../session/session';
import { loadSheet, sheetKey, useSheet, useSheetId } from './sheet';

// Choose a sheet by typing its id and loading it. Loading an id (again) re-reads everything kept
// for that sheet from the store; an id never loaded before starts an empty sheet.
function SheetChooser() {
  const [user] = useCurrentUser();
  const [, setSheetId] = useSheetId();
  const sheet = useSheet();
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const load = useMutation({
    mutationFn: (id: string) => loadSheet(id.trim(), user),
    onSuccess: async (loaded) => {
      queryClient.setQueryData(sheetKey(loaded.id), loaded);
      setSheetId(loaded.id);
      await queryClient.invalidateQueries({ queryKey: sheetKey(loaded.id) });
    },
  });

  if (!user) return <></>;

  return (
    <section data-testid="sheet-chooser">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          load.mutate(input);
        }}
      >
        <label>
          Sheet{' '}
          <input
            data-testid="sheet-id-input"
            value={input}
            onChange={(e) => {
              setInput(e.target.value);
              load.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
          Load
        </button>
        {load.isError && (
          <span data-testid="sheet-error" role="alert">
            That sheet id cannot be loaded.
          </span>
        )}
      </form>
      {sheet.data && (
        <p>
          Sheet: <strong data-testid="sheet-current-id">{sheet.data.id}</strong>
        </p>
      )}
    </section>
  );
}

export const contribution = HomeTop.fill({ order: 10, Component: SheetChooser });
