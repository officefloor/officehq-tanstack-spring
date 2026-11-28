import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { PersonColumnHeads, PersonColumns } from '../../slots/defs/personColumns';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useGrades } from './people';
import type { Person } from './people';
import { useSelectedPeople } from './selection';

// Bulk grade: a checkbox on each person's row selects them; a grade, a from-date (blank takes the
// sheet's today) and a button give every selected person that grade from that date, in list order,
// exactly as each one's own form would. Shows how many were changed; the count is gone while the
// next press runs.

type Result = { graded: number };

function SelectHead() {
  return <th>Select</th>;
}

function PersonSelect({ person }: { person: Person }) {
  const selected = useSelectedPeople();
  return (
    <td>
      <input
        type="checkbox"
        data-testid="person-select"
        checked={selected.ids.has(person.id)}
        onChange={(e) => selected.toggle(person.id, e.target.checked)}
      />
    </td>
  );
}

type Form = { grade: string; from: string };

function BulkGrade() {
  const grades = useGrades();
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [form, setForm] = useState<Form>({ grade: 'A', from: '' });
  const grade = useMutation({
    mutationFn: (v: { ids: number[] } & Form) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-grade`, {
        ids: v.ids,
        grade: v.grade,
        from: v.from.trim(),
        by: user,
      }),
    onSuccess: async () => {
      selected.clear();
      setForm((f) => ({ ...f, from: '' }));
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(grade);
  if (!user || !sheet) return null;
  const change = (patch: Partial<Form>) => {
    setForm((f) => ({ ...f, ...patch }));
    grade.reset();
  };
  return (
    <section data-testid="bulk-grade-section">
      <select data-testid="bulk-grade" value={form.grade} onChange={(e) => change({ grade: e.target.value })}>
        {grades.map((g) => (
          <option key={g} value={g}>
            {g}
          </option>
        ))}
      </select>
      <input
        data-testid="bulk-grade-from"
        placeholder="From yyyy-mm-dd (today)"
        value={form.from}
        onChange={(e) => change({ from: e.target.value })}
      />
      <button
        type="button"
        data-testid="bulk-grade-apply"
        disabled={grade.isPending}
        onClick={() => submit({ ids: [...selected.ids], ...form })}
      >
        Grade selected ({selected.ids.size})
      </button>
      {grade.isSuccess && (
        <span>
          {' '}Changed <strong data-testid="bulk-graded">{grade.data.graded}</strong>
        </span>
      )}
      {grade.isError && <span data-testid="person-error"> The selected people could not be given that grade.</span>}
    </section>
  );
}

export const contributions = [
  HomeMain.fill({ order: 10.5, Component: BulkGrade }),
  PersonColumnHeads.fill({ order: 1, Component: SelectHead }),
  PersonColumns.fill({ order: 1, Component: PersonSelect }),
];
