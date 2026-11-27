import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { useCurrentSheet, useCurrentUser } from '../session/useSession';
import { peopleQuery } from '../people/usePeople';
import { claimsQuery } from '../claims/useClaims';
import { notesQuery } from '../notes/useNotes';
import { ratesQuery } from '../rates/useRates';
import { rolesKey, type RoleView } from '../access/useAccess';
import { crewsKey, type CrewView } from '../crews/useCrews';

// Choose a sheet by typing its id and loading it. A sheet never loaded before starts empty.
// Loading (even the same id again) re-reads everything kept for the sheet from the store.
export function SheetLoader() {
  const [user] = useCurrentUser();
  const [sheet, setSheet] = useCurrentSheet();
  const [id, setId] = useState('');
  const queryClient = useQueryClient();
  const load = useSingleFlightMutation({
    mutationFn: (sheetId: string) => postJson<{ id: string }>('/api/sheets/load', { id: sheetId, user }),
    onSuccess: async (res) => {
      // The sheet's people, claims and notes are read before the sheet is shown as loaded, so the rows
      // (and every claim's status), the notes and the rates are on screen as soon as its id is. The roles and crews
      // decide which rows a user may see, so they are read first too.
      const enc = encodeURIComponent(res.id);
      await Promise.all([
        queryClient.fetchQuery(peopleQuery(res.id)),
        queryClient.fetchQuery({ queryKey: rolesKey(res.id), queryFn: () => getJson<RoleView[]>(`/api/sheets/${enc}/roles`) }),
        queryClient.fetchQuery({ queryKey: crewsKey(res.id), queryFn: () => getJson<CrewView[]>(`/api/sheets/${enc}/crews`) }),
        queryClient.fetchQuery(claimsQuery(res.id)),
        queryClient.fetchQuery(notesQuery(res.id)),
        // The rates too, so each rate row (and its withdraw button) is on screen as soon as the id is.
        queryClient.fetchQuery(ratesQuery(res.id)),
      ]);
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
