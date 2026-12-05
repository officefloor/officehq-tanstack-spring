import { useState } from 'react';
import type { FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { useClaims } from '../claims/claimsQuery';
import { usePeople } from '../people/peopleQuery';
import { dueTotal } from '../rates/dueTotal';
import { useRates } from '../rates/ratesQuery';
import { useCurrentUser, useSheetId } from '../session/session';
import { useFloor, useLate } from '../settings/settingsQuery';
import { useSheet } from '../sheet/sheetQuery';
import { fetchSnapshots, snapshotsKey } from './snapshotsQuery';
import type { Snapshot } from './snapshotsQuery';

const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** A person's due-total as their snapshot for a day recorded it (the latest written for that day);
 *  '' when none was written. */
function snapshotOn(snapshots: Snapshot[], personId: number, day: string): string {
  let found = '';
  for (const s of snapshots) {
    if (s.personId === personId && s.day === day) found = s.dueTotal;
  }
  return found;
}

// Compares two snapshot dates: per person in list order, `<name> <then> <now>`, where `then` is
// the due-total of the snapshot written when the sheet's today left the from-date (blank: the
// sheet's today) and `now` that of the to-date, or the person's due-total now when the to-date is
// blank. A missing figure is shown blank (its separating space kept), and each line is trimmed.
function SnapshotCompare() {
  const queryClient = useQueryClient();
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const people = usePeople(sheetId, user, sheet.isSuccess);
  const claims = useClaims(sheetId, user, sheet.isSuccess);
  const rates = useRates(sheetId, user, sheet.isSuccess);
  const floor = useFloor(sheetId, user, sheet.isSuccess);
  const late = useLate(sheetId, user, sheet.isSuccess);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [lines, setLines] = useState<string[]>([]);
  const [error, setError] = useState('');

  if (!user || !sheet.data) return null;
  const today = sheet.data.today ?? '';

  const compare = async (e: FormEvent) => {
    e.preventDefault();
    setLines([]);
    setError('');
    const f = from.trim() === '' ? today : from.trim();
    const t = to.trim();
    if (!DATE.test(f) || (t !== '' && !DATE.test(t))) {
      setError('A snapshot date is yyyy-mm-dd.');
      return;
    }
    if (!people.data || !claims.data || !rates.data || !today || !floor || !late) {
      setError('The sheet is not loaded yet.');
      return;
    }
    let snapshots: Snapshot[];
    try {
      snapshots = await queryClient.fetchQuery({
        queryKey: snapshotsKey(sheetId),
        queryFn: () => fetchSnapshots(sheetId, user),
        staleTime: 0,
      });
    } catch {
      setError('The snapshots could not be read.');
      return;
    }
    setLines(
      people.data.map((p) => {
        const then = snapshotOn(snapshots, p.id, f);
        const now = t === '' ? dueTotal(p, claims.data!, rates.data!, today, floor!, late!, people.data!) : snapshotOn(snapshots, p.id, t);
        return [p.name, then, now].join(' ').trim();
      }),
    );
  };

  return (
    <section data-testid="snapshot-compare-panel">
      <h2>Compare snapshots</h2>
      <form onSubmit={(e) => void compare(e)}>
        <input
          data-testid="snapshot-from"
          placeholder="from yyyy-mm-dd"
          value={from}
          onChange={(e) => {
            setFrom(e.target.value);
            setError('');
          }}
        />
        <input
          data-testid="snapshot-to"
          placeholder="to yyyy-mm-dd (blank: now)"
          value={to}
          onChange={(e) => {
            setTo(e.target.value);
            setError('');
          }}
        />
        <button type="submit" data-testid="snapshot-compare">
          Compare
        </button>
      </form>
      {error && <p data-testid="snapshot-error">{error}</p>}
      <ul>
        {lines.map((l, i) => (
          <li key={i} data-testid="snapshot-line">
            {l}
          </li>
        ))}
      </ul>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 23.5, Component: SnapshotCompare });
