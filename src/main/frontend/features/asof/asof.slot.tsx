import { useRef, useState, type FormEvent } from 'react';
import { getAsOf, setAsOfDate } from '../../api/asOf';
import { queryClient } from '../../query/queryClient';
import { SheetView } from '../../slots/defs/sheetView';

/** A real yyyy-MM-dd date. */
function isDate(s: string): boolean {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(s)) return false;
  const d = new Date(`${s}T00:00:00Z`);
  return !Number.isNaN(d.getTime()) && d.toISOString().slice(0, 10) === s;
}

/**
 * The as-of view: set a date and this screen shows the sheet as it stood at the end of that day
 * (every figure, flag, list and line), with the date standing in for the sheet's today; clear it
 * and the screen shows the sheet as it is. While it is set every change is refused. Other users'
 * screens are unaffected.
 */
function AsOf() {
  // the date the screen is shown as of: it changes only once everything on the screen has been
  // re-read for it, so whatever is taken from the screen once it shows (an export) is as of it
  const [asOf, setShown] = useState(getAsOf);
  const latest = useRef(0);
  const [date, setDate] = useState('');
  const [invalid, setInvalid] = useState(false);

  const show = async (next: string) => {
    const mine = ++latest.current;
    setAsOfDate(next);
    // everything on the screen is re-read as of the new date (or as it is now)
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
    <form data-testid="asof-form" onSubmit={submit}>
      <span>
        As of: <strong data-testid="sheet-asof">{asOf}</strong>
      </span>{' '}
      <label>
        Show as of{' '}
        <input
          data-testid="asof-date"
          placeholder="yyyy-mm-dd"
          value={date}
          onChange={(e) => {
            setDate(e.target.value);
            setInvalid(false);
          }}
        />
      </label>{' '}
      <button type="submit" data-testid="asof-set">
        Set
      </button>{' '}
      <button
        type="button"
        data-testid="asof-clear"
        onClick={() => {
          setInvalid(false);
          void show('');
        }}
      >
        Clear
      </button>
      {invalid && (
        <p role="alert" data-testid="asof-error">
          Enter a date as yyyy-mm-dd.
        </p>
      )}
    </form>
  );
}

export const contribution = SheetView.fill({ order: 1, Component: AsOf });
