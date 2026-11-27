import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSelectedPeople } from './selection';

// Bulk retire: beside the bulk grade, a date (blank takes the sheet's today) and a button retire every
// selected person (by their row checkboxes) from that date, in list order, exactly as each row's own
// retire would. Shows how many were retired; the count is gone while the next press runs.

type Result = { retired: number };

function BulkRetire() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [from, setFrom] = useState('');
  const retire = useMutation({
    mutationFn: (v: { ids: number[]; from: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-retire`, {
        ids: v.ids,
        from: v.from.trim(),
        by: user,
      }),
    onSuccess: async () => {
      selected.clear();
      setFrom('');
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(retire);
  if (!user || !sheet) return null;
  return (
    <section data-testid="bulk-retire-section">
      <input
        data-testid="bulk-retire-date"
        placeholder="Retire from yyyy-mm-dd (today)"
        value={from}
        onChange={(e) => {
          setFrom(e.target.value);
          retire.reset();
        }}
      />
      <button
        type="button"
        data-testid="bulk-retire"
        disabled={retire.isPending}
        onClick={() => submit({ ids: [...selected.ids], from })}
      >
        Retire selected ({selected.ids.size})
      </button>
      {retire.isSuccess && (
        <span>
          {' '}Retired <strong data-testid="bulk-retired">{retire.data.retired}</strong>
        </span>
      )}
      {retire.isError && <span data-testid="person-error"> The selected people could not be retired.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10.6, Component: BulkRetire });
