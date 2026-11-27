import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSingleFlightMutation } from '../../api/useSingleFlightMutation';
import { SheetBody } from '../../slots/defs/sheetBody';
import { usePersonSelection } from './usePersonSelection';

type BulkHoldResult = { held: number; refused: number };

// Hold the ticked people from a from-date (blank: the sheet's today, decided by the server) to an
// optional to-date. Each is held in list order exactly as the row's hold would; shows how many were
// held. The count goes while it runs.
function BulkHold({ sheetId, user }: { sheetId: string; user: string }) {
  const queryClient = useQueryClient();
  const { selected, clear } = usePersonSelection(sheetId);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const hold = useSingleFlightMutation({
    mutationFn: (v: { ids: number[]; from: string; to: string }) =>
      postJson<BulkHoldResult>(`/api/sheets/${encodeURIComponent(sheetId)}/people/bulk-hold`, {
        ids: v.ids,
        from: v.from || null,
        to: v.to || null,
        user,
      }),
    onSuccess: () => {
      clear();
      setFrom('');
      setTo('');
    },
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <section data-testid="bulk-hold-section">
      <h2>Hold selected people</h2>
      <p>
        {selected.size} selected{' '}
        <label>
          From{' '}
          <input
            type="date"
            data-testid="bulk-hold-from"
            value={from}
            onChange={(e) => {
              setFrom(e.target.value);
              hold.reset();
            }}
          />
        </label>{' '}
        <label>
          To{' '}
          <input
            type="date"
            data-testid="bulk-hold-to"
            value={to}
            onChange={(e) => {
              setTo(e.target.value);
              hold.reset();
            }}
          />
        </label>{' '}
        <button
          type="button"
          data-testid="bulk-hold"
          disabled={hold.isPending}
          onClick={() => {
            hold.reset();
            hold.mutate({ ids: [...selected], from: from.trim(), to: to.trim() });
          }}
        >
          Hold selected
        </button>
      </p>
      {hold.isSuccess && (
        <p>
          Held <span data-testid="bulk-held">{hold.data.held}</span>.
        </p>
      )}
      {hold.isError && (
        <p role="alert" data-testid="person-error">
          The selected people could not be held.
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 11.65, Component: BulkHold });
