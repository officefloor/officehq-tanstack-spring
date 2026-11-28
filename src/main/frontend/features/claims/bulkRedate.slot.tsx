import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { useSelectedClaims } from './selection';

type Result = { redated: number; refused: number };

// Re-date the selected claims together, each in list order (the order of people, newest claim first
// within a person) by exactly the rules of re-dating one claim; one that cannot be re-dated is left
// as it is. Shows how many were re-dated and how many refused; the counts are gone while the next
// press runs.
function BulkRedate() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const selected = useSelectedClaims();
  const [date, setDate] = useState('');
  const redate = useMutation({
    mutationFn: (v: { ids: number[]; date: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/claims/bulk-redate`, { ...v, by: user }),
    onSuccess: async () => {
      selected.clear();
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet] });
    },
  });
  const submit = useSubmitOnce(redate);
  if (!user || !sheet) return null;
  return (
    <section data-testid="bulk-redate-section">
      <input
        type="date"
        data-testid="bulk-redate-date"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          redate.reset();
        }}
      />
      <button
        type="button"
        data-testid="bulk-redate"
        disabled={redate.isPending}
        onClick={() => submit({ ids: [...selected.ids], date })}
      >
        Re-date selected ({selected.ids.size})
      </button>
      {redate.isSuccess && (
        <span>
          {' '}Re-dated <strong data-testid="bulk-redated">{redate.data.redated}</strong>, refused{' '}
          <strong data-testid="bulk-redate-refused">{redate.data.refused}</strong>
        </span>
      )}
      {redate.isError && <span data-testid="bulk-redate-error"> The selected claims could not be re-dated.</span>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 18, Component: BulkRedate });
