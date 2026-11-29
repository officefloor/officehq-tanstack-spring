import { useEffect, useState } from 'react';
import { useIsFetching, useMutation, useQueryClient } from '@tanstack/react-query';
import { getAsOf } from '../../api/asOf';
import { getPreview } from '../../api/preview';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useSession } from '../session/session';

import { sheetViewKey, type SheetView } from './today';

/** The active sheet id lives in the URL (`?sheet=`); every per-sheet query keys under it. */
export function useSheetId(): string {
  return useSearchParam('sheet', asString)[0];
}

// Choose a sheet by typing its id and loading it. Loading re-reads the sheet from the store, even
// when it is the one already active.
function SheetPicker() {
  const qc = useQueryClient();
  const session = useSession();
  const [current, setCurrent] = useSearchParam('sheet', asString);
  const [id, setId] = useState('');
  // The current id shows once the sheet's data has been read, so the screen is not acted on half-loaded:
  // some query keyed under the sheet exists, and none of them is still fetching.
  const fetching = useIsFetching({ queryKey: ['sheet', current] });
  const fullyRead = current !== '' && fetching === 0 && qc.getQueryCache().findAll({ queryKey: ['sheet', current] }).length > 0;
  // Only a load (or the first open) holds the id back: once the loaded sheet has been read, the re-reads that follow a
  // change made on it leave the id showing.
  const [settling, setSettling] = useState(true);
  useEffect(() => {
    if (!settling || !fullyRead) return;
    // The panels of a newly loaded sheet mount in the same render that first finds it read, and start their reads
    // only once mounted: look again after that, so the id waits for every panel's read.
    const t = setTimeout(() => {
      if (qc.isFetching({ queryKey: ['sheet', current] }) === 0) setSettling(false);
    }, 0);
    return () => clearTimeout(t);
  }, [settling, fullyRead, qc, current]);
  const read = current !== '' && (settling ? fullyRead : true);
  const submitOnce = useSubmitOnce();
  const load = useMutation({
    onMutate: () => setSettling(true),
    mutationFn: (sheet: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/load`, {}),
    onSuccess: async (s) => {
      // Drop whatever was cached for the sheet so it is re-read from the store.
      await qc.invalidateQueries({ queryKey: ['sheet', s.id] });
      // a screen set to an as-of date shows the sheet as it stood then, re-read above: not the live one loaded
      // (nor, with a preview date, the sheet as of its real today)
      if (getAsOf() === '' && getPreview() === '') qc.setQueryData(sheetViewKey(s.id), s);
      setCurrent(s.id);
    },
  });

  if (!session.data?.user) return null;

  return (
    <form
      data-testid="sheet-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          load.reset();
          return load.mutateAsync(id.trim());
        });
      }}
    >
      <input
        data-testid="sheet-id-input"
        placeholder="Sheet id"
        value={id}
        onChange={(e) => {
          setId(e.target.value);
          load.reset();
        }}
      />
      <button type="submit" data-testid="sheet-load" disabled={load.isPending}>
        Load sheet
      </button>{' '}
      Sheet: <strong data-testid="sheet-current-id">{read ? current : ''}</strong>
      {load.isError && (
        <span data-testid="sheet-load-error" role="alert">
          Enter a sheet id (letters, digits, '.', '_' or '-').
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 10, Component: SheetPicker });
