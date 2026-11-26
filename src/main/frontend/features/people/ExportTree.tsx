import { useCallback, useEffect, useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { dueTotalOf } from '../claims/dueTotal';
import { useClaims } from '../claims/useClaims';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';
import { gradeOn, usePeople } from './usePeople';

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/** The other sheets of the sheet's whole tree (its root and the root's descendants), by sheet id. */
function useTreeSheets(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'tree', 'live'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/tree`, { live: true }),
  });
}

type Line = string[];

/**
 * One sheet's lines — every person in list order, with the grade in force on the sheet's today and
 * the due-total as shown — or undefined until every read they use has (re)loaded.
 */
function useSheetLines(sheetId: string): Line[] | undefined {
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const ratesQuery = useRates(sheetId);
  const sheetQuery = useSheet(sheetId);
  const settingsQuery = useSettings(sheetId);
  const ready = [peopleQuery, claimsQuery, ratesQuery, sheetQuery, settingsQuery].every((q) => q.isSuccess && !q.isFetching);
  const people = peopleQuery.data;
  const claims = claimsQuery.data;
  const rates = ratesQuery.data;
  const today = sheetQuery.data?.today;
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  return useMemo(() => {
    if (!ready || !people || !claims) return undefined;
    return people.map((p) => {
      const due = dueTotalOf(p, claims, rates, today, floor, charges, people);
      return [sheetId, p.name, gradeOn(p, today) ?? '', due === undefined ? 'n/a' : showHundredths(due)];
    });
  }, [ready, people, claims, rates, today, floor, charges, sheetId]);
}

const sameLines = (a: Line[] | undefined, b: Line[] | undefined) =>
  a === b || (!!a && !!b && a.length === b.length && a.every((l, i) => l.join('\u0000') === b[i].join('\u0000')));

/** Reads another tree sheet's lines and reports them; shows nothing. */
function TreeSheetLines({ sheetId, report }: { sheetId: string; report: (id: string, l: Line[] | undefined) => void }) {
  const lines = useSheetLines(sheetId);
  useEffect(() => {
    report(sheetId, lines);
  }, [sheetId, lines, report]);
  useEffect(() => () => report(sheetId, undefined), [sheetId, report]);
  return null;
}

/**
 * Downloads the people of the whole tree as CSV: this sheet's people first in list order, then the
 * other sheets of the tree by sheet id, each person with their sheet, name, grade and due-total.
 */
export function ExportTree({ sheetId }: { sheetId: string }) {
  const own = useSheetLines(sheetId);
  const treeQuery = useTreeSheets(sheetId);
  const others = treeQuery.data;
  const [reported, setReported] = useState<Record<string, Line[] | undefined>>({});
  const report = useCallback((id: string, l: Line[] | undefined) => {
    setReported((r) => (sameLines(r[id], l) ? r : { ...r, [id]: l }));
  }, []);
  const ready = own !== undefined && treeQuery.isSuccess && !treeQuery.isFetching
    && (others ?? []).every((id) => reported[id] !== undefined);

  const download = () => {
    const lines: Line[] = [['sheet', 'name', 'grade', 'due-total'], ...own!];
    for (const id of others ?? []) lines.push(...reported[id]!);
    const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
    const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = `tree-${sheetId}.csv`;
    document.body.appendChild(a);
    a.click();
    a.remove();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  };

  return (
    <>
      {(others ?? []).map((id) => <TreeSheetLines key={id} sheetId={id} report={report} />)}
      <button type="button" data-testid="export-tree" disabled={!ready} onClick={download}>
        Export tree CSV
      </button>
    </>
  );
}
