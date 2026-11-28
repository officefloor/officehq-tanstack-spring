import { useEffect, useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { AppHeader } from '../../slots/defs/appHeader';
import { requestPreview, setRequestPreview } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

function isDate(d: string): boolean {
  if (!DATE.test(d)) return false;
  const t = new Date(`${d}T00:00:00Z`);
  return !Number.isNaN(t.getTime()) && t.toISOString().slice(0, 10) === d;
}

// The preview date of this screen (the `preview` search param): while set, every figure is shown as
// if the sheet's today were that date, over the sheet's current records; every change still goes
// through on the sheet's real today, and nothing a change of today does happens. It belongs to this
// screen only — other users are unaffected. Setting or clearing it re-reads everything.
function Preview() {
  const [user] = useCurrentUser();
  const [preview, setPreview] = useSearchParam('preview', asString);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);
  const queryClient = useQueryClient();
  // the requests follow the URL (a reload of the page keeps the preview date)
  if (requestPreview() !== preview) setRequestPreview(preview);
  const shown = useRef(preview);
  useEffect(() => {
    if (shown.current === preview) return;
    shown.current = preview;
    void queryClient.resetQueries();
  }, [preview, queryClient]);

  if (!user) return null;

  const apply = (d: string) => {
    setRequestPreview(d);
    setPreview(d);
    if (shown.current !== d) {
      shown.current = d;
      void queryClient.resetQueries();
    }
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const d = date.trim();
    if (!isDate(d)) {
      setInvalid(true);
      return;
    }
    setInvalid(false);
    apply(d);
  };

  return (
    <div data-testid="preview-panel">
      <form onSubmit={submit}>
        <input
          data-testid="preview-date"
          type="text"
          placeholder="Preview yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setInvalid(false);
          }}
        />
        <button type="submit" data-testid="preview-set">
          Preview
        </button>
        <button
          type="button"
          data-testid="preview-clear"
          onClick={() => {
            setInvalid(false);
            apply('');
          }}
        >
          Clear preview
        </button>
        {invalid && <span data-testid="preview-error">Enter a date (yyyy-mm-dd).</span>}
      </form>
      <span>
        Preview <strong data-testid="sheet-preview">{preview}</strong>
      </span>
    </div>
  );
}

export const contribution = AppHeader.fill({ order: 26, Component: Preview });
