import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { setAsOf, setShownAsOf, useShownAsOf } from '../../api/asOf';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { useSession } from '../session/session';
import { useSheetId } from '../sheet/sheet.slot';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The as-of date of this screen: while one is set, the whole sheet is shown as it stood at the end of that day, with
// that date standing in for its today, and every change is refused. It belongs to this screen only; other users, and
// this user's other screens, are unaffected. Setting or clearing it re-reads the whole sheet; the date shows once that
// is done.
function SheetAsOf() {
  const qc = useQueryClient();
  const session = useSession();
  const sheet = useSheetId();
  const shown = useShownAsOf();
  const [date, setDate] = useState('');
  const submitOnce = useSubmitOnce();
  const apply = useMutation({
    mutationFn: async (asOf: string) => {
      if (asOf !== '' && (!DATE.test(asOf) || Number.isNaN(Date.parse(asOf)))) throw new Error('not a date');
      setAsOf(asOf);
      await qc.invalidateQueries({ queryKey: ['sheet'] });
      // what was re-read may bring new parts of the screen, with reads of their own: the date shows once they are done too
      for (let i = 0; i < 100; i++) {
        await new Promise((r) => setTimeout(r, 50));
        if (qc.isFetching({ queryKey: ['sheet'] }) === 0) break;
      }
      return asOf;
    },
    onSuccess: (asOf) => setShownAsOf(asOf),
  });

  if (!session.data?.user || sheet === '') return null;

  return (
    <form
      data-testid="asof-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          apply.reset();
          return apply.mutateAsync(date.trim());
        });
      }}
    >
      As of: <strong data-testid="sheet-asof">{shown}</strong>{' '}
      <input
        data-testid="asof-date"
        placeholder="YYYY-MM-DD"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          apply.reset();
        }}
      />
      <button type="submit" data-testid="asof-set" disabled={apply.isPending}>
        Show as of
      </button>{' '}
      <button
        type="button"
        data-testid="asof-clear"
        disabled={apply.isPending}
        onClick={() =>
          submitOnce(() => {
            apply.reset();
            return apply.mutateAsync('');
          })
        }
      >
        Show now
      </button>
      {apply.isError && (
        <span data-testid="asof-error" role="alert">
          {' '}Enter a real date as YYYY-MM-DD.
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 25, Component: SheetAsOf });
