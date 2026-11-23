import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { PREVIEW, currentPreview, setCurrentPreview } from '../../api/http';
import { SheetMain } from '../../slots/defs/sheetMain';
import { asString, useSearchParam } from '../../url/useSearchParam';

/**
 * This screen's preview date: while one is set, every figure on the screen is shown as if the
 * sheet's today were that date (overdue, late charges, holds, deferrals, retirements, the grade and
 * rate in force), over the sheet's current records. Every change still uses the sheet's real today,
 * and nothing a change of today does happens. The date is sent with every read (api/http.ts), taken
 * as today by the screen's own figures (features/sheet/sheetToday.ts) and kept in the URL; it
 * belongs to this screen only.
 */
function PreviewPanel({ sheetId }: { sheetId: string; user: string }) {
  const [preview, setPreview] = useSearchParam(PREVIEW, asString);
  const [typed, setTyped] = useState('');
  const [error, setError] = useState('');
  const queryClient = useQueryClient();

  // The URL is where the date lives; requests read it from the http module, kept in step here.
  if (currentPreview() !== preview) setCurrentPreview(preview);

  const apply = async (date: string) => {
    setCurrentPreview(date);
    setPreview(date === '' ? undefined : date);
    // Every figure is re-read against the previewed date (or the sheet's real today).
    await queryClient.resetQueries({ queryKey: ['sheet', sheetId] });
    await queryClient.invalidateQueries();
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    setError('');
    const date = typed.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || Number.isNaN(Date.parse(`${date}T00:00:00Z`))) {
      setError('Enter a date (yyyy-mm-dd).');
      return;
    }
    void apply(date);
  };

  return (
    <section data-testid="preview-panel">
      <p>
        Preview: <strong data-testid="sheet-preview">{preview}</strong>
      </p>
      <form onSubmit={submit}>
        <label>
          Preview as of today{' '}
          <input
            type="date"
            data-testid="preview-date"
            value={typed}
            onChange={(e) => {
              setTyped(e.target.value);
              setError('');
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="preview-set">
          Set
        </button>{' '}
        <button
          type="button"
          data-testid="preview-clear"
          onClick={() => {
            setError('');
            void apply('');
          }}
        >
          Clear
        </button>
      </form>
      {error && (
        <p role="alert" data-testid="preview-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetMain.fill({ order: 1, Component: PreviewPanel });
