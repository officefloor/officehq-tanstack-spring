import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useState } from 'react';
import { HomePage } from '../../slots/defs/homePage';
import { useSheetFigures } from '../header/header.slot';
import { csvValue } from '../people/export.slot';
import { gradeOn } from '../people/people';
import { usePersonDues } from '../rates/due.slot';
import { NA, format } from '../rates/rates';
import { useSheetToday } from '../sheet/today';
import { fetchTree, treeKey } from './search';

type Run = { sheets: string[]; n: number };

// One sheet's people, in list order, as CSV lines "<sheet>,<name>,<grade>,<due-total>", handed up once read.
function SheetRows({ sheet, report }: { sheet: string; report: (sheet: string, lines: string[] | undefined) => void }) {
  const { people, loaded } = useSheetFigures(sheet);
  const dues = usePersonDues(sheet);
  const today = useSheetToday(sheet);
  const lines = loaded
    ? people.map((p) => {
        const due = dues.get(p.id);
        const grade = today === undefined ? p.grade : gradeOn(p, today);
        return [sheet, p.name, grade, due === undefined ? NA : format(due)].map(csvValue).join(',');
      })
    : undefined;
  const key = lines?.join('\n');
  useEffect(() => {
    report(sheet, key === undefined ? undefined : key === '' ? [] : key.split('\n'));
  }, [sheet, report, key]);
  return null;
}

// Downloads the people of the whole tree as a CSV file: a header line, then one line per person — this sheet's people
// first in list order, then the other sheets of the tree (its ancestors and descendants) by sheet id. Each press
// re-reads the tree and its sheets from the store.
function ExportTree({ sheet }: { sheet: string }) {
  const qc = useQueryClient();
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
    const others = await qc.fetchQuery({ queryKey: treeKey(sheet), queryFn: () => fetchTree(sheet), staleTime: 0 });
    const sheets = [sheet, ...[...others].sort((a, b) => (a < b ? -1 : a > b ? 1 : 0))];
    await Promise.all(sheets.map((s) => qc.invalidateQueries({ queryKey: ['sheet', s] })));
    const n = count + 1;
    setCount(n);
    setRun({ sheets, n });
  };

  const report = useCallback((s: string, lines: string[] | undefined) => {
    setFound((prev) => (prev[s] === lines || (prev[s] && lines && prev[s]!.join('\n') === lines.join('\n')) ? prev : { ...prev, [s]: lines }));
  }, []);

  const all = run?.sheets.map((s) => found[s]);
  const done = all !== undefined && all.every((l) => l !== undefined);

  useEffect(() => {
    if (!run || !done) return;
    const lines = ['sheet,name,grade,due-total', ...all!.flatMap((l) => l!)];
    const blob = new Blob([lines.map((l) => l + '\n').join('')], { type: 'text/csv;charset=utf-8' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `tree-${sheet}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
    setRun(undefined);
    setFound({});
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [done, run]);

  return (
    <p>
      {run?.sheets.map((s) => <SheetRows key={`${run.n}-${s}`} sheet={s} report={report} />)}
      <button type="button" data-testid="export-tree" onClick={() => void press()}>
        Export tree (CSV)
      </button>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 21.7, Component: ExportTree });
