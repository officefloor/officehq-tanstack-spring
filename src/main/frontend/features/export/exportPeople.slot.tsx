import { useMutation } from '@tanstack/react-query';
import { HomeMain } from '../../slots/defs/homeMain';
import { getJson } from '../../api/http';
import { useCurrentSheet, useCurrentUser } from '../session/session';
import { gradeOn } from '../people/people';
import type { Person } from '../people/people';
import type { Claim } from '../claims/claims';
import { ratesOn } from '../rates/rates';
import type { Rate } from '../rates/rates';
import { personDueTotal } from '../rates/rates.slot';
import { claimDue } from '../rates/rates';
import { claimPeriodDate, periodOf } from '../periods/periods';
import { personPeriodCarried, personPeriodDue } from '../periods/periods.slot';
import type { Period } from '../periods/periods';
import { lateOf, policyVersionOn } from '../sheet/sheet';
import { counts, heldIds } from '../claims/claims';
import { sumKnown } from '../rates/rates';
import type { SheetInfo } from '../sheet/sheet';
import type { PoolRow } from '../pools/pools';

// Downloads the sheet's people (and, by further buttons, its claims and its pools) as a CSV file: name, grade in force today, retired-from (or nothing)
// and due-total as shown — one line per person in list order, retired people included. The sheet
// is re-read from the store when the button is pressed, so the file holds what it holds now — or,
// while the screen's as-of date is set, what it held then: the reads go through getJson, which
// carries the as-of date, so every figure (grade, retired-from, due, cut) is the as-of one. Likewise,
// while the screen's preview date is set, getJson carries it, so the file holds the preview figures
// (the sheet's today is the preview date, over its current records).

/** A CSV value: wrapped in double quotes (any quote inside doubled) when it holds a comma, a quote or a line break. */
export function csvValue(v: string): string {
  return /[",\r\n]/.test(v) ? `"${v.replace(/"/g, '""')}"` : v;
}

/** The people as CSV: a header line, then one line per person; every line ends with a line feed. */
export function peopleCsv(info: SheetInfo, people: Person[], claims: Claim[], rates: Rate[]): string {
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  const lines = [['name', 'grade', 'retired-from', 'due-total']];
  for (const p of people) {
    lines.push([
      p.name,
      gradeOn(p, info.today) ?? '',
      p.retiredFrom ?? '',
      personDueTotal(p, claims, rates, byGrade, info.floor, late),
    ]);
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

/**
 * The claims as CSV: a header line, then one line per claim — people in list order (retired people
 * included), each person's claims oldest first — with number, due and period as the claims list shows them.
 */
export function claimsCsv(info: SheetInfo, people: Person[], claims: Claim[], rates: Rate[], periods: Period[]): string {
  const late = lateOf(info);
  const lines = [['person', 'number', 'date', 'amount', 'due', 'status', 'period']];
  for (const p of people) {
    // claims come newest first: reversed, oldest first
    const mine = claims.filter((c) => c.personId === p.id).reverse();
    for (const c of mine) {
      lines.push([
        p.name,
        c.number ?? '',
        c.date,
        c.amount,
        claimDue(c, gradeOn(p, c.date), rates, info.floor, late),
        c.status,
        periodOf(periods, claimPeriodDate(c))?.name ?? '',
      ]);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

/**
 * The pools as CSV: a header line, then one line per member — pools in the order added, each pool's
 * members in the order added — a pool member as pool:<name>, and the cut as shown (empty when none).
 */
export function poolsCsv(pools: PoolRow[]): string {
  const lines = [['pool', 'member', 'share', 'cut']];
  for (const p of pools) {
    for (const m of p.members) {
      lines.push([p.name, m.poolId != null ? `pool:${m.name}` : m.name, m.share, m.cut ?? '']);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

/**
 * The period figures as CSV: a header line, then one line per person and period — people in list
 * order (as peopleCsv), periods in the order added — with the due and carried figures as the rows show them.
 */
export function periodsCsv(info: SheetInfo, people: Person[], claims: Claim[], rates: Rate[], periods: Period[]): string {
  const late = lateOf(info);
  const byGrade = ratesOn(rates, info.today);
  const added = [...periods].sort((a, b) => a.id - b.id);
  const lines = [['person', 'period', 'figure', 'carried']];
  for (const p of people) {
    for (const q of added) {
      lines.push([
        p.name,
        q.name,
        personPeriodDue(q, p, claims, rates, byGrade, info.floor, late),
        personPeriodCarried(q, periods, p, claims, rates, byGrade, info.floor, late),
      ]);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

/**
 * The people of the whole tree as CSV: a header line, then one line per person — each sheet's people
 * in its list order, with their grade on that sheet's today and due-total as that sheet shows them.
 */
export function treeCsv(sheets: { id: string; info: SheetInfo; people: Person[]; claims: Claim[]; rates: Rate[] }[]): string {
  const lines = [['sheet', 'name', 'grade', 'due-total']];
  for (const s of sheets) {
    const late = lateOf(s.info);
    const byGrade = ratesOn(s.rates, s.info.today);
    for (const p of s.people) {
      lines.push([s.id, p.name, gradeOn(p, s.info.today) ?? '', personDueTotal(p, s.claims, s.rates, byGrade, s.info.floor, late)]);
    }
  }
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

/** A policy version as the server lists it: from null is in force from the start; claims is how many claims it is the policy version of. */
export type PolicyVersionLine = { version: number; from: string | null; key: string; value: string | null; claims: number };

/**
 * The policy versions as CSV: a header line, then one line per version, oldest first, with its from-date
 * (empty: from the start), key, value (empty: cleared), the count of claims whose policy version it is
 * (the version in force on the claim's date) and the due figures of those of them that count, added up
 * (each as the claims list shows it; an n/a adds nothing).
 */
export function policyCsv(info: SheetInfo, versions: PolicyVersionLine[], people: Person[], claims: Claim[], rates: Rate[]): string {
  const late = lateOf(info);
  const held = heldIds(people);
  const byId = new Map(people.map((p) => [p.id, p]));
  const froms = versions.map((v) => v.from);
  const dues: string[][] = versions.map(() => []);
  for (const c of claims) {
    const n = policyVersionOn(froms, c.date);
    if (n === 0 || !counts(c, held)) continue;
    const person = byId.get(c.personId);
    dues[n - 1].push(claimDue(c, person ? gradeOn(person, c.date) : undefined, rates, info.floor, late));
  }
  const lines = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
  versions.forEach((v, i) => {
    lines.push([String(v.version), v.from ?? '', v.key, v.value ?? '', String(v.claims), sumKnown(dues[i])]);
  });
  return lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
}

export function saveFile(name: string, text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

function ExportPeople() {
  const [user] = useCurrentUser();
  const [sheet] = useCurrentSheet();
  const exportPeople = useMutation({
    mutationFn: async () => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const [info, people, claims, rates] = await Promise.all([
        getJson<SheetInfo>(base),
        getJson<Person[]>(`${base}/people`),
        getJson<Claim[]>(`${base}/claims`),
        getJson<Rate[]>(`${base}/rates`),
      ]);
      saveFile(`people-${sheet}.csv`, peopleCsv(info, people, claims, rates));
    },
  });
  const exportClaims = useMutation({
    mutationFn: async () => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const [info, people, claims, rates, periods] = await Promise.all([
        getJson<SheetInfo>(base),
        getJson<Person[]>(`${base}/people`),
        getJson<Claim[]>(`${base}/claims`),
        getJson<Rate[]>(`${base}/rates`),
        getJson<Period[]>(`${base}/periods`),
      ]);
      saveFile(`claims-${sheet}.csv`, claimsCsv(info, people, claims, rates, periods));
    },
  });
  const exportPools = useMutation({
    mutationFn: async () => {
      const pools = await getJson<PoolRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`);
      saveFile(`pools-${sheet}.csv`, poolsCsv(pools));
    },
  });
  const exportPeriods = useMutation({
    mutationFn: async () => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const [info, people, claims, rates, periods] = await Promise.all([
        getJson<SheetInfo>(base),
        getJson<Person[]>(`${base}/people`),
        getJson<Claim[]>(`${base}/claims`),
        getJson<Rate[]>(`${base}/rates`),
        getJson<Period[]>(`${base}/periods`),
      ]);
      saveFile(`periods-${sheet}.csv`, periodsCsv(info, people, claims, rates, periods));
    },
  });
  const exportTree = useMutation({
    mutationFn: async () => {
      const all = await getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/whole-tree`);
      // this sheet first, then the other sheets of the tree by sheet id
      const ids = [sheet, ...all.filter((id) => id !== sheet).sort()];
      const sheets = await Promise.all(ids.map(async (id) => {
        const base = `/api/sheets/${encodeURIComponent(id)}`;
        const [info, people, claims, rates] = await Promise.all([
          getJson<SheetInfo>(base),
          getJson<Person[]>(`${base}/people`),
          getJson<Claim[]>(`${base}/claims`),
          getJson<Rate[]>(`${base}/rates`),
        ]);
        return { id, info, people, claims, rates };
      }));
      saveFile(`tree-${sheet}.csv`, treeCsv(sheets));
    },
  });
  const exportPolicy = useMutation({
    mutationFn: async () => {
      const base = `/api/sheets/${encodeURIComponent(sheet)}`;
      const [info, versions, people, claims, rates] = await Promise.all([
        getJson<SheetInfo>(base),
        getJson<PolicyVersionLine[]>(`${base}/policy-versions`),
        getJson<Person[]>(`${base}/people`),
        getJson<Claim[]>(`${base}/claims`),
        getJson<Rate[]>(`${base}/rates`),
      ]);
      saveFile(`policy-${sheet}.csv`, policyCsv(info, versions, people, claims, rates));
    },
  });
  if (!user || !sheet) return null;

  return (
    <section data-testid="export">
      <button
        type="button"
        data-testid="export-people"
        disabled={exportPeople.isPending}
        onClick={() => exportPeople.mutate()}
      >
        Export people (CSV)
      </button>
      <button
        type="button"
        data-testid="export-claims"
        disabled={exportClaims.isPending}
        onClick={() => exportClaims.mutate()}
      >
        Export claims (CSV)
      </button>
      <button
        type="button"
        data-testid="export-pools"
        disabled={exportPools.isPending}
        onClick={() => exportPools.mutate()}
      >
        Export pools (CSV)
      </button>
      <button
        type="button"
        data-testid="export-periods"
        disabled={exportPeriods.isPending}
        onClick={() => exportPeriods.mutate()}
      >
        Export periods (CSV)
      </button>
      <button
        type="button"
        data-testid="export-tree"
        disabled={exportTree.isPending}
        onClick={() => exportTree.mutate()}
      >
        Export tree people (CSV)
      </button>
      <button
        type="button"
        data-testid="export-policy"
        disabled={exportPolicy.isPending}
        onClick={() => exportPolicy.mutate()}
      >
        Export policy versions (CSV)
      </button>
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 11, Component: ExportPeople });
