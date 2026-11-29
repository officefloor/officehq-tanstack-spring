import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { setPreview, setShownPreview, useShownPreview } from '../../api/preview';
import { useSubmitOnce } from '../../api/useSubmitOnce';
import { AppBar } from '../../slots/defs/appBar';
import { useSession } from '../session/session';
import { useSheetId } from '../sheet/sheet.slot';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// The preview date of this screen: while one is set, every figure on the screen is shown as if the sheet's today were
// that date, over the sheet's current records. Every change still uses the sheet's real today, and nothing a change of
// today does (snapshots, scores, auto-closing) happens. It belongs to this screen only; other users are unaffected.
// Setting or clearing it re-reads the whole sheet; the date shows once that is done.
function SheetPreview() {
  const qc = useQueryClient();
  const session = useSession();
  const sheet = useSheetId();
  const shown = useShownPreview();
  const [date, setDate] = useState('');
  const submitOnce = useSubmitOnce();
  const apply = useMutation({
    mutationFn: async (preview: string) => {
      if (preview !== '' && (!DATE.test(preview) || Number.isNaN(Date.parse(preview)))) throw new Error('not a date');
      setPreview(preview);
      await qc.invalidateQueries({ queryKey: ['sheet'] });
      // what was re-read may bring new parts of the screen, with reads of their own: the date shows once they are done too
      for (let i = 0; i < 100; i++) {
        await new Promise((r) => setTimeout(r, 50));
        if (qc.isFetching({ queryKey: ['sheet'] }) === 0) break;
      }
      return preview;
    },
    onSuccess: (preview) => setShownPreview(preview),
  });

  if (!session.data?.user || sheet === '') return null;

  return (
    <form
      data-testid="preview-form"
      onSubmit={(e) => {
        e.preventDefault();
        submitOnce(() => {
          apply.reset();
          return apply.mutateAsync(date.trim());
        });
      }}
    >
      Preview: <strong data-testid="sheet-preview">{shown}</strong>{' '}
      <input
        data-testid="preview-date"
        placeholder="YYYY-MM-DD"
        value={date}
        onChange={(e) => {
          setDate(e.target.value);
          apply.reset();
        }}
      />
      <button type="submit" data-testid="preview-set" disabled={apply.isPending}>
        Preview
      </button>{' '}
      <button
        type="button"
        data-testid="preview-clear"
        disabled={apply.isPending}
        onClick={() =>
          submitOnce(() => {
            apply.reset();
            return apply.mutateAsync('');
          })
        }
      >
        Clear preview
      </button>
      {apply.isError && (
        <span data-testid="preview-date-error" role="alert">
          {' '}Enter a real date as YYYY-MM-DD.
        </span>
      )}
    </form>
  );
}

export const contribution = AppBar.fill({ order: 27, Component: SheetPreview });
