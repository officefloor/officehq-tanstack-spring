import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { usePersonDues } from '../rates/due.slot';
import { NA, format } from '../rates/rates';
import { shownName } from '../people/people';
import { fetchTree, matches, treeKey } from './search';

type Run = { text: string; sheets: string[]; n: number };

// One sheet's matching people, in list order, as "<sheet id> <name> <due-total>" lines, handed up once read.
function SheetMatches({ sheet, text, report }: { sheet: string; text: string; report: (sheet: string, lines: string[] | undefined) => void }) {
  const { people, loaded } = useSheetFigures(sheet);
  const dues = usePersonDues(sheet);
  const lines = loaded
    ? people.filter((p) => matches(text, [p.name, ...(p.aliases ?? [])])).map((p) => {
        const due = dues.get(p.id);
        return `${sheet} ${shownName(p)} ${due === undefined ? NA : format(due)}`;
      })
    : undefined;
  const key = lines?.join('\n');
  useEffect(() => {
    report(sheet, key === undefined ? undefined : key === '' ? [] : key.split('\n'));
  }, [sheet, report, key]);
  return null;
}

// A search over this sheet and every other sheet of its tree (its ancestors and descendants): every person whose name
// or an alias contains the typed text (case ignored), one line per person — this sheet's people first in list order,
// then the other sheets' by sheet id. Each press re-reads the tree and its sheets from the store.
function Search({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
  const [text, setText] = useState('');
  const [run, setRun] = useState<Run | undefined>(undefined);
  const [count, setCount] = useState(0);
  const [found, setFound] = useState<Record<string, string[] | undefined>>({});

  useEffect(() => {
    setRun(undefined);
    setFound({});
  }, [sheet]);

  const press = async () => {
    setRun(undefined);
    setFound({});
    const searched = text;
    const others = await qc.fetchQuery({ queryKey: treeKey(sheet), queryFn: () => fetchTree(sheet), staleTime: 0 });
    const sheets = [sheet, ...[...others].sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))];
    await Promise.all(sheets.map((s) => qc.invalidateQueries({ queryKey: ['sheet', s] })));
    const n = count + 1;
    setCount(n);
    setRun({ text: searched, sheets, n });
  };

  const report = useCallback((s: string, lines: string[] | undefined) => {
    setFound((prev) => (prev[s] === lines || (prev[s] && lines && prev[s]!.join('\n') === lines.join('\n')) ? prev : { ...prev, [s]: lines }));
  }, []);

  const all = run?.sheets.map((s) => found[s]);
  const done = all !== undefined && all.every((l) => l !== undefined);
  const lines = done ? all!.flatMap((l) => l!) : [];

  return (
    <section data-testid="search-panel">
      {run?.sheets.map((s) => <SheetMatches key={`${run.n}-${s}`} sheet={s} text={run.text} report={report} />)}
      <form onSubmit={(e) => { e.preventDefault(); void press(); }}>
        <input data-testid="search-name" value={text} onChange={(e) => setText(e.target.value)} placeholder="Search the tree" />
        <button type="submit" data-testid="search">Search</button>
        {' '}Found: <strong data-testid="search-count">{done ? lines.length : ''}</strong>
      </form>
      <ul>
        {lines.map((l, i) => <li key={i} data-testid="search-line">{l}</li>)}
      </ul>
    </section>
  );
}

export const contribution = HomePage.fill({ order: 90, Component: Search });
