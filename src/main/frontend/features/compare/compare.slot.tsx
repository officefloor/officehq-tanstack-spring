import { useRef, useState } from 'react';
import { HomeMain } from '../../slots/defs/homeMain';
import { asUser, currentAsOf, getJsonNow } from '../../api/http';
import { useCurrentUser } from '../session/session';
import type { Sheet } from '../sheet/sheet';
import { useSheetToday } from '../sheet/sheet';
import { usePeople } from '../people/people';
import { useClaims } from '../claims/claims';
import { fromCents, useRates } from '../rates/rates';
import { useSettings } from '../settings/settings';
import { sheetFigures } from '../claims/totals';
import { usePools } from '../pools/pools';
import { figuresOf } from '../consolidated/consolidated';
import { useSheetGrades } from '../grades/grades';

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The other sheet's per-grade due-totals as its own summary shows them (at its own today); null
 *  when no sheet with that id exists (reading it never starts one). */
async function otherGradeCents(other: string, user: string): Promise<Record<string, bigint> | null> {
  if (!/^[A-Za-z0-9_.-]{1,100}$/.test(other)) return null;
  const { exists } = await getJsonNow<{ exists: boolean }>(`${base(other)}/exists`, asUser(user));
  if (!exists) return null;
  const sheet = await getJsonNow<Sheet>(base(other), asUser(user));
  return (await figuresOf(other, sheet.today, user, currentAsOf())).gradeCents;
}

// Compares this sheet with another, by id: one line per grade of this sheet,
// `<grade> <this sheet's summary due-total> <the other sheet's>` (0.00 for a grade the other sheet
// has no one on); a sheet that does not exist gives no lines.
function SheetCompare({ sheetId }: { sheetId: string }) {
  const sheetGrades = useSheetGrades(sheetId);
  const [user] = useCurrentUser();
  const people = usePeople(sheetId).data;
  const claims = useClaims(sheetId).data;
  const rates = useRates(sheetId).data;
  const settings = useSettings(sheetId).data;
  const pools = usePools(sheetId).data;
  const today = useSheetToday();
  const [other, setOther] = useState('');
  const [result, setResult] = useState<Record<string, bigint> | null>(null);
  const run = useRef(0);

  const own =
    people && claims && rates && settings && pools ? sheetFigures({ today, people, claims, rates, settings, pools }).gradeCents : undefined;

  const compare = async () => {
    const n = ++run.current;
    setResult(null);
    let got: Record<string, bigint> | null = null;
    try {
      got = await otherGradeCents(other.trim(), user);
    } catch {
      got = null;
    }
    if (n === run.current) setResult(got);
  };

  const lines =
    result === null || own === undefined
      ? []
      : sheetGrades.map((g) => `${g} ${fromCents(own[g] ?? 0n)} ${fromCents(result[g] ?? 0n)}`);

  return (
    <section data-testid="compare-panel">
      <h2>Compare with another sheet</h2>
      <label>
        Sheet id{' '}
        <input data-testid="compare-sheet" type="text" value={other} onChange={(e) => setOther(e.target.value)} />
      </label>{' '}
      <button type="button" data-testid="compare" onClick={() => void compare()}>
        Compare
      </button>
      <ul data-testid="compare-lines">
        {lines.map((l) => (
          <li key={l} data-testid="compare-line">{l}</li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 10.6, Component: SheetCompare });
