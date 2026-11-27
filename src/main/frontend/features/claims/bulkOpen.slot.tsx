import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSelectedClaims } from './selection';

type Result = { opened: number; refused: number };

// Open the selected claims together: each that can be opened is opened, numbered in list order (the
// order of people, newest claim first within a person); each that cannot is left as it is. Shows
// how many were opened and how many refused; the counts are gone while the next press runs.
function BulkOpen() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const open = useMutation({
    mutationFn: (ids: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-open`, { ids, by: user }),
    onSuccess: async () => {
      selected.clear();
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(open);
  if (!user || !sheet) return null;
  return (
    <section data-testid="bulk">
      <button type="button" data-testid="bulk-open" disabled={open.isPending} onClick={() => submit([...selected.ids])}>
        Open selected ({selected.ids.size})
      </button>
      {open.isSuccess && (
        <span>
          {' '}Opened <strong data-testid="bulk-opened">{open.data.opened}</strong>, refused{' '}
          <strong data-testid="bulk-refused">{open.data.refused}</strong>
        </span>
      )}
      {open.isError && <span data-testid="bulk-open-error"> The selected claims could not be opened.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 15, Component: BulkOpen });
