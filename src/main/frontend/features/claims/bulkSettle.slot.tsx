import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSelectedClaims } from './selection';

type Result = { settled: number; refused: number };

// Settle the selected claims together, each in list order (the order of people, newest claim first
// within a person) by exactly the rules of settling one claim: one that goes to PENDING counts as
// settled, one that cannot be settled is left as it is. Shows how many were settled and how many
// refused; the counts are gone while the next press runs.
function BulkSettle() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const settle = useMutation({
    mutationFn: (ids: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-settle`, { ids, by: user }),
    onSuccess: async () => {
      selected.clear();
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(settle);
  if (!user || !sheet) return null;
  return (
    <section data-testid="bulk-settle-section">
      <button type="button" data-testid="bulk-settle" disabled={settle.isPending} onClick={() => submit([...selected.ids])}>
        Settle selected ({selected.ids.size})
      </button>
      {settle.isSuccess && (
        <span>
          {' '}Settled <strong data-testid="bulk-settled">{settle.data.settled}</strong>, refused{' '}
          <strong data-testid="bulk-settle-refused">{settle.data.refused}</strong>
        </span>
      )}
      {settle.isError && <span data-testid="bulk-settle-error"> The selected claims could not be settled.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 16, Component: BulkSettle });
