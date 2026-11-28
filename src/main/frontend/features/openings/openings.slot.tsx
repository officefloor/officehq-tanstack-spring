import { useState } from 'react';
import type { FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { periodsKey } from '../periods/periods';

type Result = { set: number };

// The opening balances paste: lines of name,period,amount — a person on the sheet (by name or alias),
// a period on the sheet, and an amount of two decimals, 0.00 or more. Every line is checked first; if
// any fails nothing changes and the box shows an error. Each line adds its amount to the person's
// carried figure for the period. Shows how many lines went through; the count is gone while the next
// paste runs.
function Openings() {
  const [sheet] = useCurrentSheet();
  // a fresh box (nothing typed, no old count or error) for each sheet loaded
  return <OpeningsBox key={sheet} />;
}

function OpeningsBox() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [text, setText] = useState('');

  const pasting = useMutation({
    mutationFn: (t: string) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheet)}/openings`, { text: t, by: user }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: periodsKey(sheet) });
    },
  });
  const submit = useSubmitOnce(pasting);

  if (!user || !sheet) return null;

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit(text);
  };

  return (
    <form onSubmit={onSubmit} data-testid="opening-import-form">
      <textarea
        data-testid="opening-import"
        placeholder="name,period,amount — one opening balance per line"
        rows={3}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          if (pasting.isError) pasting.reset();
        }}
      />
      <button type="submit" data-testid="opening-import-submit" disabled={pasting.isPending}>
        Paste opening balances
      </button>
      {pasting.isSuccess && (
        <span>
          {' '}Set <strong data-testid="opening-import-done">{pasting.data.set}</strong>
        </span>
      )}
      {pasting.isError && (
        <span data-testid="opening-error">
          {' '}Each line needs a person on the sheet (name or alias), a period on the sheet and an amount
          of two decimals, 0.00 or more; nothing was pasted.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 9.65, Component: Openings });
