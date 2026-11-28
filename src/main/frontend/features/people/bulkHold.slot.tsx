import { useState } from 'react';
import type { ChangeEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSelectedPeople } from './selection';

// Bulk hold: beside the other bulk buttons, a from-date (blank takes the sheet's today), an optional
// to-date and a button hold every selected person (by their row checkboxes), in list order, exactly as
// each row's own hold would. Shows how many were held; the count is gone while the next press runs.

type Result = { held: number };
type Form = { from: string; to: string };
const EMPTY: Form = { from: '', to: '' };

function BulkHold() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedPeople();
  const [form, setForm] = useState<Form>(EMPTY);
  const hold = useMutation({
    mutationFn: (v: { ids: number[] } & Form) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/people/bulk-hold`, {
        ids: v.ids,
        from: v.from.trim(),
        to: v.to.trim(),
        by: user,
      }),
    onSuccess: async () => {
      selected.clear();
      setForm(EMPTY);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(hold);
  if (!user || !sheet) return null;
  const change = (field: keyof Form) => (e: ChangeEvent<HTMLInputElement>) => {
    setForm((f) => ({ ...f, [field]: e.target.value }));
    hold.reset();
  };
  return (
    <section data-testid="bulk-hold-section">
      <input data-testid="bulk-hold-from" placeholder="Hold from yyyy-mm-dd (today)" value={form.from} onChange={change('from')} />
      <input data-testid="bulk-hold-to" placeholder="to yyyy-mm-dd" value={form.to} onChange={change('to')} />
      <button
        type="button"
        data-testid="bulk-hold"
        disabled={hold.isPending}
        onClick={() => submit({ ids: [...selected.ids], ...form })}
      >
        Hold selected ({selected.ids.size})
      </button>
      {hold.isSuccess && (
        <span>
          {' '}Held <strong data-testid="bulk-held">{hold.data.held}</strong>
        </span>
      )}
      {hold.isError && <span data-testid="person-error"> The selected people could not be held (check the dates).</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10.7, Component: BulkHold });
