import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { postJson } from '../../api/http';
import { useSubmitOnce } from '../../query/submitOnce';
import { useCurrentSheet, useCurrentUser } from '../session/session';

// The year-end rollover (a steward only): a fiscal year (yyyy) and a button. It generates the next
// fiscal year's twelve monthly periods exactly as the fiscal year generator does, and adds each
// person's open figure at the end of the old year's last period to their carried figure for the new
// year's first period. Shows how many periods were made (gone while the next press runs); a year that
// is not yyyy, a year with no periods, or anyone but a steward is refused with the error, which goes
// when the year is changed or the form submitted again.
function Rollover() {
  const [sheet] = useCurrentSheet();
  // a fresh form (nothing typed, no old count or error) for each sheet loaded
  return <RolloverForm key={sheet} />;
}

function RolloverForm() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const queryClient = useQueryClient();
  const [year, setYear] = useState('');
  const roll = useMutation({
    mutationFn: (y: string) =>
      postJson<{ made: number }>(`/api/sheets/${encodeURIComponent(sheet)}/periods/rollover`, {
        year: y.trim(),
        by: user,
      }),
    onSettled: async () => {
      // periods, openings and everything figured from them
      await queryClient.invalidateQueries();
    },
  });
  const submit = useSubmitOnce(roll);
  if (!user || !sheet) return null;
  return (
    <form
      data-testid="rollover-form"
      onSubmit={(e) => {
        e.preventDefault();
        submit(year);
      }}
    >
      <input
        data-testid="rollover-year"
        placeholder="Fiscal year to roll over yyyy"
        inputMode="numeric"
        value={year}
        onChange={(e) => {
          setYear(e.target.value);
          if (roll.isError) roll.reset();
        }}
      />
      <button type="submit" data-testid="rollover" disabled={roll.isPending}>
        Roll the year over
      </button>
      {roll.isSuccess && (
        <span>
          {' '}Made <strong data-testid="rollover-made">{roll.data.made}</strong>
        </span>
      )}
      {roll.isError && (
        <span data-testid="rollover-error">
          {' '}Only a steward may roll over a fiscal year (yyyy) that has periods.
        </span>
      )}
    </form>
  );
}

export const contribution = HomeMain.fill({ order: 9.66, Component: Rollover });
