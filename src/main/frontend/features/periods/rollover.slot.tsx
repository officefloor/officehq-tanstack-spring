import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HttpError, postJson } from '../../api/http';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { SheetBody } from '../../slots/defs/sheetBody';

type Result = { made: number };

/**
 * The year-end rollover (stewards only): for the fiscal year typed, generates the next fiscal year's
 * twelve periods exactly as the fiscal year generator does, and adds each person's open figure at
 * the end of the old year's last period to their carried figure for the new year's first period.
 * A year that is not a whole number, a year with no periods, or anyone but a steward is refused,
 * which shows the error and changes nothing. Shows how many periods the last press made; the count
 * goes while the next press runs.
 *
 * Undo (stewards only) takes back the sheet's last rollover on the sheet-today it was made: the
 * periods it generated are removed and the opening balances it set taken back. Nothing to undo, a
 * later day, or a generated period a claim now belongs to is refused with the error.
 */
function Rollover({ sheetId, user }: { sheetId: string; user: string }) {
  const [year, setYear] = useState('');
  const queryClient = useQueryClient();
  const [roll, submit] = useSubmitOnce({
    mutationFn: (body: { year: string; user: string }) =>
      postJson<Result>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/rollover`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });
  const [undo, submitUndo] = useSubmitOnce({
    mutationFn: (body: { user: string }) =>
      postJson<{ fy: string }>(`/api/sheets/${encodeURIComponent(sheetId)}/periods/rollover/undo`, body),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] }),
  });

  return (
    <form
      data-testid="rollover-form"
      onSubmit={(e) => {
        e.preventDefault();
        undo.reset();
        submit({ year: year.trim(), user });
      }}
    >
      <h3>Year-end rollover</h3>
      Roll over fiscal year: FY
      <input
        data-testid="rollover-year"
        aria-label="Fiscal year to roll over"
        placeholder="yyyy"
        inputMode="numeric"
        value={year}
        onChange={(e) => {
          setYear(e.target.value);
          roll.reset();
          undo.reset();
        }}
      />{' '}
      <button type="submit" data-testid="rollover" disabled={roll.isPending}>
        Roll over
      </button>
      <button
        type="button"
        data-testid="rollover-undo"
        disabled={undo.isPending}
        onClick={() => {
          roll.reset();
          submitUndo({ user });
        }}
      >
        Undo last rollover
      </button>
      {undo.isSuccess && <> Rollover of {undo.data.fy} undone.</>}
      {roll.isSuccess && (
        <>
          {' '}Periods made: <strong data-testid="rollover-made">{roll.data.made}</strong>
        </>
      )}
      {roll.isError && (
        <p role="alert" data-testid="rollover-error">
          The year could not be rolled over
          {roll.error instanceof HttpError && roll.error.status === 403
            ? ': only a steward may roll the year over.'
            : roll.error instanceof HttpError && roll.error.status === 409
            ? ': that fiscal year has no periods.'
            : ': the year must be a whole number, yyyy.'}
        </p>
      )}
      {undo.isError && (
        <p role="alert" data-testid="rollover-error">
          The last rollover could not be undone
          {undo.error instanceof HttpError && undo.error.status === 403
            ? ': only a steward may undo a rollover.'
            : ': there is none to undo, it was made on another day, or a claim belongs to a period it made.'}
        </p>
      )}
    </form>
  );
}

export const contribution = SheetBody.fill({ order: 7.6, Component: Rollover });
