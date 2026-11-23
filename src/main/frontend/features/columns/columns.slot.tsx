import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { putJson } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { PEOPLE_COLUMNS, columnsKey, useColumns } from './columns';
import type { ColumnsView, PeopleColumn } from './columns';

/** A checkbox per people-list column: which columns the signed-in user's screen shows. Each box
 *  is saved as it is ticked, for this user only; nothing is audited. */
function ColumnChooser({ sheetId, user }: { sheetId: string; user: string }) {
  const columns = useColumns(sheetId, user);
  const queryClient = useQueryClient();
  const [error, setError] = useState('');
  const key = columnsKey(sheetId, user);

  const save = useMutation({
    mutationFn: ({ column, shown }: { column: PeopleColumn; shown: boolean }) =>
      putJson<ColumnsView>(`/api/sheets/${encodeURIComponent(sheetId)}/columns`, { user, column, shown }),
    // The box follows the click at once; each save touches only its own column, so saves made
    // in quick succession never undo one another.
    onMutate: ({ column, shown }) => {
      setError('');
      queryClient.setQueryData<ColumnsView>(key, (was) => {
        const hidden = (was?.hidden ?? []).filter((c) => c !== column);
        return { hidden: shown ? hidden : [...hidden, column] };
      });
    },
    onError: () => {
      setError('That column choice could not be saved.');
      void queryClient.invalidateQueries({ queryKey: key });
    },
  });

  if (!columns.data) return <></>;
  const hidden = columns.data.hidden;

  return (
    <section data-testid="columns-panel">
      Columns:{' '}
      {PEOPLE_COLUMNS.map((c) => (
        <label key={c}>
          <input
            type="checkbox"
            data-testid={`column-${c}`}
            checked={!hidden.includes(c)}
            onChange={(e) => save.mutate({ column: c, shown: e.target.checked })}
          />
          {c}{' '}
        </label>
      ))}
      {error && <p role="alert">{error}</p>}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 9, Component: ColumnChooser });
