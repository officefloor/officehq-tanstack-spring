import { getCurrentJson } from '../../api/http';
import { SheetView } from '../../slots/defs/sheetView';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePeople } from '../people/usePeople';
import { useDueTotals } from '../rates/rates.slot';
import { money, useClaimDue } from '../rates/useRates';
import { gradeOn } from '../people/usePeople';
import { useClaims } from '../claims/useClaims';
import { periodOf, usePeriods } from '../periods/usePeriods';
import { usePools } from '../pools/usePools';
import { policyVersionOn, useSettings } from '../access/useAccess';
import { usePersonPeriodCarried, usePersonPeriodDueTotal } from '../periods/periods.slot';

// Every export is built from the figures this screen shows: while a preview date is set
// (features/preview), the reads behind them carry it, so an export taken then uses the preview
// figures (dues, late charges, the grade and rate in force) — never the sheet's real today.

/** A CSV value: one holding a comma, a quote or a line break is wrapped in double quotes, with any
 *  quote inside doubled. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/** Downloads the lines as a CSV file, each line ending with a line feed. */
function downloadCsv(lines: string[], filename: string) {
  const blob = new Blob([lines.map((l) => `${l}\n`).join('')], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

/**
 * Downloads the people as a CSV file: a header line, then one line per person in list order,
 * retired people included, with the grade in force today, the retired-from date or nothing, and
 * the due-total as the person's row shows it. Lines end with a line feed.
 */
function ExportPeople({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const dueOfPerson = useDueTotals(sheetId);

  const download = () => {
    const lines = [
      'name,grade,retired-from,due-total',
      ...people.map((p) => {
        const due = dueOfPerson(p.id);
        return [p.name, p.grade, p.retiredFrom ?? '', due === null ? 'n/a' : money(due)].map(csvValue).join(',');
      }),
    ];
    downloadCsv(lines, `people-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-people" onClick={download}>
        Export people (CSV)
      </button>
    </p>
  );
}

/**
 * Downloads the claims as a CSV file: a header line, then one line per claim, people in list order
 * (retired people included, shown or not) and each person's claims oldest first, with the number,
 * date, amount, due, status and period as the claim's row shows them (an empty number or period,
 * a due of n/a). Quoting and line ends as the people export.
 */
function ExportClaims({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  // the server lists claims newest first
  const claims = useClaims(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);

  const download = () => {
    const lines = ['person,number,date,amount,due,status,period'];
    for (const p of people) {
      const mine = claims.filter((c) => c.personId === p.id).reverse();
      for (const c of mine) {
        const due = dueOfClaim(c, gradeOn(p, c.date));
        lines.push(
          [p.name, c.number ?? '', c.date, c.amount, due === null ? 'n/a' : money(due), c.status, periodOf(periods, c.dueBy)?.name ?? '']
            .map(csvValue)
            .join(','),
        );
      }
    }
    downloadCsv(lines, `claims-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-claims" onClick={download}>
        Export claims (CSV)
      </button>
    </p>
  );
}

/**
 * Downloads the pools as a CSV file: a header line, then one line per member, pools in the order
 * added and each pool's members in the order added, a pool member as pool:<name>, with the share
 * and the cut as the pool shows them (an empty cut when none). Quoting and line ends as the people
 * export.
 */
function ExportPools({ sheetId }: { sheetId: string }) {
  const pools = usePools(sheetId).data ?? [];

  const download = () => {
    const lines = ['pool,member,share,cut'];
    for (const pool of pools) {
      for (const m of pool.members) {
        lines.push(
          [pool.name, m.poolId !== null ? `pool:${m.name}` : m.name, m.share, m.cut ?? ''].map(csvValue).join(','),
        );
      }
    }
    downloadCsv(lines, `pools-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-pools" onClick={download}>
        Export pools (CSV)
      </button>
    </p>
  );
}

/**
 * Downloads the period figures as a CSV file: a header line, then one line per person and period,
 * people in list order and periods in the order added, with the due-total and carried figure as
 * the person's row shows them. Quoting and line ends as the people export.
 */
function ExportPeriods({ sheetId }: { sheetId: string }) {
  const people = usePeople(sheetId).data ?? [];
  const periods = usePeriods(sheetId).data ?? [];
  const due = usePersonPeriodDueTotal(sheetId);
  const carried = usePersonPeriodCarried(sheetId);

  const download = () => {
    const lines = ['person,period,figure,carried'];
    // periods in the order added: by their id, as the server assigns them
    const added = [...periods].sort((a, b) => a.id - b.id);
    for (const p of people) {
      for (const q of added) {
        lines.push([p.name, q.name, money(due(q, p.id)), money(carried(q, p.id))].map(csvValue).join(','));
      }
    }
    downloadCsv(lines, `periods-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-periods" onClick={download}>
        Export period figures (CSV)
      </button>
    </p>
  );
}

/**
 * Downloads the people of the sheet's whole tree as a CSV file: a header line, then one line per
 * person — this sheet's people first in list order, then the other sheets' of the tree by sheet id —
 * with their sheet, name, grade in force on that sheet's today and due-total (n/a when none), as
 * the server works them out from the store now. Quoting and line ends as the people export.
 */
function ExportTree({ sheetId }: { sheetId: string }) {
  const download = async () => {
    const rows = await getCurrentJson<{ sheet: string; name: string; grade: string; dueTotal: string }[]>(
      `/api/sheets/${encodeURIComponent(sheetId)}/tree-search/tree`,
    );
    const lines = [
      'sheet,name,grade,due-total',
      ...rows.map((r) => [r.sheet, r.name, r.grade, r.dueTotal].map(csvValue).join(',')),
    ];
    downloadCsv(lines, `tree-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-tree" onClick={() => void download()}>
        Export tree people (CSV)
      </button>
    </p>
  );
}

/**
 * Downloads the person's statement as a CSV file: a header line, then one line per claim of theirs
 * bound by their last statement, oldest first, with the number, date, amount, the bound figure as
 * the claim's row shows it (n/a when none) and status. Quoting and line ends as the people export.
 */
function PersonExportStatement({ sheetId, personId }: { sheetId: string; personId: number }) {
  const person = (usePeople(sheetId).data ?? []).find((p) => p.id === personId);
  // the server lists claims newest first
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);

  const download = () => {
    const lines = ['number,date,amount,figure,status'];
    const bound = claims.filter((c) => c.personId === personId && c.stated).reverse();
    for (const c of bound) {
      const due = dueOfClaim(c, gradeOn(person, c.date));
      lines.push([c.number ?? '', c.date, c.amount, due === null ? 'n/a' : money(due), c.status].map(csvValue).join(','));
    }
    downloadCsv(lines, `statement-${sheetId}-${personId}.csv`);
  };

  return (
    <td>
      <button type="button" data-testid="person-export-statement" onClick={download}>
        Export statement (CSV)
      </button>
    </td>
  );
}

function ExportStatementHead() {
  return <th>Statement export</th>;
}

/**
 * Downloads the policy versions as a CSV file: a header line, then one line per policy version in
 * the order made, with its number, from-date, the setting key and value that made it, the count of
 * the claims whose policy version it is (deleted claims not counted, as the policy lines show) and
 * the due of those claims added up (a claim with no due adds nothing). Quoting and line ends as
 * the people export.
 */
function ExportPolicy({ sheetId }: { sheetId: string }) {
  const settings = useSettings(sheetId).data;
  const people = usePeople(sheetId).data ?? [];
  const claims = useClaims(sheetId).data ?? [];
  const dueOfClaim = useClaimDue(sheetId);

  const download = () => {
    const lines = ['version,from,key,value,claims,due-total'];
    (settings?.policyChanges ?? []).forEach((c, i) => {
      const version = i + 1;
      const counted = claims.filter((cl) => cl.status !== 'DELETED' && policyVersionOn(settings, cl.date) === version);
      let total = 0n;
      for (const cl of counted) {
        const person = people.find((p) => p.id === cl.personId);
        const due = dueOfClaim(cl, gradeOn(person, cl.date));
        if (due !== null) total += due;
      }
      lines.push(
        [String(version), c.from ?? '', c.key, c.value ?? '', String(counted.length), money(total)].map(csvValue).join(','),
      );
    });
    downloadCsv(lines, `policy-${sheetId}.csv`);
  };

  return (
    <p>
      <button type="button" data-testid="export-policy" onClick={download}>
        Export policy versions (CSV)
      </button>
    </p>
  );
}

export const contributions = [
  PersonHead.fill({ order: 31, Component: ExportStatementHead }),
  PersonRow.fill({ order: 31, Component: PersonExportStatement }),
  SheetView.fill({ order: 11, Component: ExportPeople }),
  SheetView.fill({ order: 11.1, Component: ExportClaims }),
  SheetView.fill({ order: 11.2, Component: ExportPools }),
  SheetView.fill({ order: 11.3, Component: ExportPeriods }),
  SheetView.fill({ order: 11.4, Component: ExportTree }),
  SheetView.fill({ order: 11.5, Component: ExportPolicy }),
];
