import { useRef, useState } from 'react';
import type { FormEvent } from 'react';
import { getJson } from '../../api/http';
import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';

/** The comparison of a sheet with another, as the store holds both now: one line per grade of this
 *  sheet, `<grade> <this sheet's summary due-total> <the other's>`; none when the other does not exist. */
function fetchCompare(sheetId: string, other: string, user: string) {
  return getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/compare/${encodeURIComponent(other)}`, user);
}

// Compares this sheet with another, by id: per grade, the summary due-totals of both sheets
// (0.00 for a grade the other sheet has no one on). A sheet that does not exist gives no lines.
function CompareSheet() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const [other, setOther] = useState('');
  const [result, setResult] = useState<{ sheet: string; lines: string[] }>({ sheet: '', lines: [] });
  const [error, setError] = useState('');
  const run = useRef(0);

  if (!user || !sheet.data) return null;
  // Lines are shown only for the sheet they were worked out for.

  const compare = async (e: FormEvent) => {
    e.preventDefault();
    const mine = ++run.current;
    setResult({ sheet: '', lines: [] });
    setError('');
    const o = other.trim();
    if (!/^[A-Za-z0-9._-]{1,100}$/.test(o)) {
      setError('A sheet id is letters, digits, dots, dashes or underscores.');
      return;
    }
    try {
      const result = await fetchCompare(sheetId, o, user);
      if (run.current === mine) setResult({ sheet: sheetId, lines: result });
    } catch {
      if (run.current === mine) setError('The sheets could not be compared.');
    }
  };

  return (
    <section data-testid="compare-panel">
      <h2>Compare with another sheet</h2>
      <form onSubmit={(e) => void compare(e)}>
        <input
          data-testid="compare-sheet"
          placeholder="other sheet id"
          value={other}
          onChange={(e) => {
            setOther(e.target.value);
            setError('');
          }}
        />
        <button type="submit" data-testid="compare">
          Compare
        </button>
      </form>
      {error && <p data-testid="compare-error">{error}</p>}
      <ul>
        {(result.sheet === sheetId ? result.lines : []).map((l, i) => (
          <li key={i} data-testid="compare-line">
            {l}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 23.6, Component: CompareSheet });
