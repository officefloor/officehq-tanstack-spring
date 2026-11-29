import { useState, useSyncExternalStore } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { HomePage } from '../../slots/defs/homePage';
import { PeopleHead, PersonCells } from '../../slots/defs/personRow';
import { useGrades, type Grade } from './people';

// The people selected for a bulk action, per sheet: kept on the screen only, shared by each person's
// checkbox and the bulk grade panel.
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

export function usePersonSelection(sheet: string): Set<number> {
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

export function clearPersonSelection(sheet: string) {
  selected.delete(sheet);
  changed();
}

function SelectHead() {
  return <th>Select</th>;
}

// A person's checkbox, first in their row's extra cells.
function PersonSelect({ sheet, personId }: { sheet: string; personId: number }) {
  const ids = usePersonSelection(sheet);
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        aria-label="Select person"
        checked={ids.has(personId)}
        onChange={(e) => setSelected(sheet, personId, e.target.checked)}
      />
    </td>
  );
}

// Gives every selected person a grade from a date (blank: the sheet's today), in list order, exactly as
// saving them through the person form would. Shows how many were changed; the count is cleared while a
// new press runs. A refusal changes nobody.
function BulkGrade({ sheet }: { sheet: string }) {
  const grades = useGrades(sheet);
  const qc = useQueryClient();
  const ids = usePersonSelection(sheet);
  const [grade, setGrade] = useState<Grade>('A');
  const [from, setFrom] = useState('');
  const once = useSubmitOnce();
  const run = useMutation({
    mutationFn: (body: { ids: number[]; grade: Grade; from: string }) =>
      postJson<{ changed: number }>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-grade`, body),
    onSuccess: async () => {
      clearPersonSelection(sheet);
      setFrom('');
      await qc.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });

  return (
    <p>
      <label>
        Grade{' '}
        <select
          data-testid="bulk-grade"
          value={grade}
          onChange={(e) => {
            setGrade(e.target.value as Grade);
            run.reset();
          }}
        >
          {grades.map((g) => (
            <option key={g} value={g}>
              {g}
            </option>
          ))}
        </select>
      </label>{' '}
      <label>
        from{' '}
        <input
          data-testid="bulk-grade-from"
          placeholder="YYYY-MM-DD"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            run.reset();
          }}
        />
      </label>{' '}
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={run.isPending}
        onClick={() =>
          once(() => {
            run.reset();
            return run.mutateAsync({ ids: [...ids], grade, from: from.trim() });
          })
        }
      >
        Grade selected people ({ids.size})
      </button>
      {run.isSuccess && (
        <>
          {' '}Changed: <strong data-testid="bulk-graded">{run.data.changed}</strong>
        </>
      )}
      {run.isError && (
        <span data-testid="person-error" role="alert">
          {' '}The selected people could not be given the grade; check the date (YYYY-MM-DD) and try again.
        </span>
      )}
    </p>
  );
}

export const contributions = [
  PeopleHead.fill({ order: 1, Component: SelectHead }),
  PersonCells.fill({ order: 1, Component: PersonSelect }),
  HomePage.fill({ order: 19, Component: BulkGrade }),
];
