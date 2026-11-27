import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { getPreviewOwner, setPreview, usePreview } from '../../api/preview';
import { SheetBody } from '../../slots/defs/sheetBody';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

// This user's screen previewed on a date. While one is set, every figure on the screen is shown over
// the sheet's current records as if the sheet's today were that date; every change still uses the
// sheet's real today, and nothing a change of today does happens. Other users' screens are unaffected.
function Preview({ user }: { sheetId: string; user: string }) {
  const preview = usePreview();
  const [date, setDate] = useState('');
  const [error, setError] = useState(false);
  const queryClient = useQueryClient();

  const apply = async (next: string) => {
    setPreview(next, user);
    // Everything on the screen is re-read on the new date (or on the real today).
    await queryClient.invalidateQueries();
  };

  // Another user signed in on this screen does not see the preview set by the one before.
  useEffect(() => {
    if (getPreviewOwner() !== '' && getPreviewOwner() !== user) void apply('');
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [user]);

  return (
    <section data-testid="preview-panel">
      <form
        onSubmit={(e) => {
          e.preventDefault();
          const d = date.trim();
          if (d !== '' && (!DATE.test(d) || Number.isNaN(Date.parse(d)))) {
            setError(true);
            return;
          }
          setError(false);
          void apply(d);
        }}
      >
        <p>
          Preview: <strong data-testid="sheet-preview">{preview}</strong>
        </p>
        <label>
          Preview on{' '}
          <input
            type="date"
            data-testid="preview-date"
            value={date}
            onChange={(e) => {
              setDate(e.target.value);
              setError(false);
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="preview-set">
          Set preview
        </button>{' '}
        <button
          type="button"
          data-testid="preview-clear"
          onClick={() => {
            setError(false);
            setDate('');
            void apply('');
          }}
        >
          Clear preview
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="preview-error">
          The preview date must be a date (YYYY-MM-DD).
        </p>
      )}
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 1.5, Component: Preview });
