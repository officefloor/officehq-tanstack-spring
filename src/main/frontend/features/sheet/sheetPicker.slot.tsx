import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { useSubmitOnce } from '../../query/submitOnce';
import { AppHeader } from '../../slots/defs/appHeader';
import { postJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { usePeople } from '../people/people';
import { useClaims } from '../claims/claims';

// Choose a sheet by typing its id and loading it. Loading re-reads everything kept for that sheet
// from the store (every query under ['sheet', id] is invalidated).
function SheetPicker() {
  const [user] = useCurrentUser();
  const [sheet, setSheet] = useCurrentSheet();
  const [id, setId] = useState('');
  const queryClient = useQueryClient();
  const people = usePeople();
  const claims = useClaims();
  const load = useMutation({
    mutationFn: (s: string) =>
      postJson<{ id: string }>(`/api/sheets/${encodeURIComponent(s.trim())}/load`, {}),
    onSuccess: async (s) => {
      setSheet(s.id);
      await queryClient.invalidateQueries({ queryKey: ['sheet', s.id] });
    },
  });
  const submitLoad = useSubmitOnce(load);

  if (!user) return null;

  const submit = (e: FormEvent) => {
    e.preventDefault();
    submitLoad(id);
  };

  return (
    <div data-testid="sheet">
      <form onSubmit={submit}>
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
          Load
        </button>
        {load.isError && <span data-testid="sheet-load-error">Enter a sheet id to load.</span>}
      </form>
      {/* the sheet shows as loaded once its people and claims are read, so its rows are on screen */}
      {sheet && !load.isPending && people.isSuccess && claims.isSuccess && (
        <span>
          Sheet <strong data-testid="sheet-current-id">{sheet}</strong>
        </span>
      )}
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 10, Component: SheetPicker });
