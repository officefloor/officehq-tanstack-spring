import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { setRequestPreview } from '../../api/http';
import { AppHeader } from '../../slots/defs/appHeader';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

// The preview control: show every figure on the sheet as if its today were a date, over the
// sheet's current records. The date belongs to this screen only (URL search param `preview`) and
// travels with every read (see api/http.ts); every change still uses the sheet's real today, and
// nothing a change of today does (snapshots, scores, auto-closing) happens.
function Preview() {
  const [user] = useCurrentUser();
  const [preview, setPreview] = useSearchParam('preview', asString);
  const queryClient = useQueryClient();
  const [input, setInput] = useState('');
  const [error, setError] = useState('');

  // Kept in step with the URL before any query this render starts can run.
  setRequestPreview(preview);

  // Once the date changes, everything on screen is re-read under it (or at the real today).
  const shownPreview = useRef(preview);
  useEffect(() => {
    if (shownPreview.current === preview) return;
    shownPreview.current = preview;
    void queryClient.resetQueries();
  }, [preview, queryClient]);

  if (!user) return null;

  const change = (date: string) => {
    if (date !== shownPreview.current) {
      shownPreview.current = date;
      setRequestPreview(date);
      void queryClient.resetQueries();
    }
    setPreview(date || undefined);
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const date = input.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(date) || !isRealDate(date)) {
      setError('The preview date is a date, yyyy-mm-dd.');
      return;
    }
    setError('');
    change(date);
  };

  return (
    <form onSubmit={submit}>
      Preview: <strong data-testid="sheet-preview">{preview}</strong>{' '}
      <input
        type="date"
        data-testid="preview-date"
        aria-label="Preview date"
        value={input}
        onChange={(e) => {
          setInput(e.target.value);
          setError('');
        }}
      />{' '}
      <button type="submit" data-testid="preview-set">
        Set preview
      </button>{' '}
      <button
        type="button"
        data-testid="preview-clear"
        onClick={() => {
          setError('');
          change('');
        }}
      >
        Clear preview
      </button>
      {error && <span data-testid="preview-error" role="alert">{error}</span>}
    </form>
  );
}

function isRealDate(iso: string): boolean {
  const d = new Date(`${iso}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === iso;
}

export const contribution = AppHeader.fill({ order: 16, Component: Preview });
