import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import type { Claim } from '../claims/useClaims';
import { claimsKey } from '../claims/useClaims';
import type { Person } from '../people/usePeople';
import { peopleKey } from '../people/usePeople';
import type { NoteEntry } from '../notes/notes.slot';
import { notesKey } from '../notes/notes.slot';
import type { DelegationEntry, RoleEntry } from '../roles/useRoles';
import { delegationsKey, rolesKey } from '../roles/useRoles';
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
      // The sheet shows as loaded only once its people, claims and notes are read (and the roles
      // and delegations that decide which people a user sees), so its rows are on screen with it.
      const base = `/api/sheets/${encodeURIComponent(res.id)}`;
      await Promise.all([
        queryClient.fetchQuery({ queryKey: peopleKey(res.id), queryFn: () => getJson<Person[]>(`${base}/people`) }),
        queryClient.fetchQuery({ queryKey: claimsKey(res.id), queryFn: () => getJson<Claim[]>(`${base}/claims`) }),
        queryClient.fetchQuery({ queryKey: notesKey(res.id), queryFn: () => getJson<NoteEntry[]>(`${base}/notes`) }),
        queryClient.fetchQuery({ queryKey: rolesKey(res.id), queryFn: () => getJson<RoleEntry[]>(`${base}/roles`) }),
        queryClient.fetchQuery({ queryKey: delegationsKey(res.id), queryFn: () => getJson<DelegationEntry[]>(`${base}/delegations`) }),
      ]).catch(() => undefined);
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
