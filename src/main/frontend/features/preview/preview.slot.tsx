import { useRef, useState, type FormEvent } from 'react';
import { getPreview, setPreviewDate } from '../../api/preview';
import { queryClient } from '../../query/queryClient';
import { SheetView } from '../../slots/defs/sheetView';

/** A real yyyy-MM-dd date. */
function isDate(s: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const d = new Date(`${s}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === s;
}

/**
 * The preview date: set a date and every figure on this screen is shown as if the sheet's today
 * were that date (overdue, late charges, holds, deferrals, retirements, the grade and rate in
 * force), over the sheet's current records; clear it and the screen shows the sheet's real today.
 * Every change still uses the sheet's real today, and nothing a change of today does happens.
 * Other users' screens are unaffected.
 */
function Preview() {
  // the date previewed: it changes only once everything on the screen has been re-read for it
  const [preview, setShown] = useState(getPreview);
  const latest = useRef(0);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);

  const show = async (next: string) => {
    const mine = ++latest.current;
    setPreviewDate(next);
    // everything on the screen is re-read for the previewed date (or the real today)
    await queryClient.invalidateQueries();
    if (mine === latest.current) setShown(next);
  };

  const submit = (e: FormEvent) => {
    e.preventDefault();
    const d = date.trim();
    if (!isDate(d)) {
      setInvalid(true);
      return;
    }
    setInvalid(false);
    void show(d);
  };

  return (
    <form data-testid="preview-form" onSubmit={submit}>
      <span>
        Preview: <strong data-testid="sheet-preview">{preview}</strong>
      </span>{' '}
      <label>
        Preview as if today were{' '}
        <input
          data-testid="preview-date"
          placeholder="yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setInvalid(false);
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
          setInvalid(false);
          void show('');
        }}
      >
        Clear
      </button>
      {invalid && (
        <p role="alert" data-testid="preview-error">
          Enter a date as yyyy-mm-dd.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 1.5, Component: Preview });
