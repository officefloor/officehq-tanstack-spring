import { useSyncExternalStore } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { ClaimCells } from '../../slots/defs/claimRow';
import { HomePage } from '../../slots/defs/homePage';

// The claims selected to open together, per sheet: kept on the screen only, shared by each claim's
// checkbox and the one "Open selected" button.
const selected = new Map<string, Set<number>>();
const listeners = new Set<() => void>();
let version = 0;

function changed() {
  version++;
  listeners.forEach((l) => l());
}

function subscribe(l: () => void) {
  listeners.add(l);
  return () => listeners.delete(l);
}

export function useSelection(sheet: string): Set<number> {
  useSyncExternalStore(subscribe, () => version);
  return selected.get(sheet) ?? new Set<number>();
}

function setSelected(sheet: string, id: number, on: boolean) {
  const ids = new Set(selected.get(sheet) ?? []);
  if (on) ids.add(id);
  else ids.delete(id);
  selected.set(sheet, ids);
  changed();
}

export function clearSelection(sheet: string) {
  selected.delete(sheet);
  changed();
}

// A claim's checkbox, first in its row's extra cells.
function ClaimSelect({ sheet, claimId }: { sheet: string; claimId: number; date: string }) {
  const ids = useSelection(sheet);
  return (
    <input
      type="checkbox"
      data-testid="claim-select"
      aria-label="Select claim"
      checked={ids.has(claimId)}
      onChange={(e) => setSelected(sheet, claimId, e.target.checked)}
    />
  );
}

type Result = { opened: number; refused: number };

// Opens every selected claim that can be opened, numbered in list order (people in list order, a
// person's claims newest first); each that cannot is left as it is. Shows how many were opened and
// how many refused; the counts are cleared while a new press runs.
function BulkOpen({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const ids = useSelection(sheet);
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (claimIds: number[]) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-open`, { ids: claimIds }),
    onSuccess: async () => {
      clearSelection(sheet);
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <button
        type="button"
        data-testid="bulk-open"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync([...ids]);
          })
        }
      >
        Open selected claims ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Opened: <strong data-testid="bulk-opened">{run.data.opened}</strong>
          {' '}Refused: <strong data-testid="bulk-refused">{run.data.refused}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="bulk-open-error" role="alert">
          {' '}The selected claims could not be opened; try again.
        </span>
      )}
    </p>
  );
}

export const contributions = [
  ClaimCells.fill({ order: 0, Component: ClaimSelect }),
  HomePage.fill({ order: 16, Component: BulkOpen }),
];
