import { useMutation } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetBody } from '../../slots/defs/sheetBody';
import { claimDue } from '../claims/figure';
import { counts, useClaims } from '../claims/useClaims';
import { usePeople } from '../people/usePeople';
import { showHundredths, useRates } from '../rates/useRates';
import { useFloor, useLate, useSettings } from '../settings/useSettings';
import { useSheet } from '../sheet/useSheet';

/** One policy version with the ids of its claims (DELETED ones left out). */
type VersionRow = { version: number; from: string; key: string; value: string; claimIds: number[] };

/** One CSV value: wrapped in double quotes (inner quotes doubled) when it holds a comma, quote or line break. */
function csvValue(value: string): string {
  return /[",\r\n]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

/**
 * Downloads the policy versions as CSV, oldest first: `version,from,key,value,claims,due-total`, with
 * the count of the version's claims and the due of those that count, added up. It reads; it records nothing.
 */
function ExportPolicy({ sheetId }: { sheetId: string }) {
  const peopleQuery = usePeople(sheetId);
  const claimsQuery = useClaims(sheetId);
  const ratesQuery = useRates(sheetId);
  const sheetQuery = useSheet(sheetId);
  const settingsQuery = useSettings(sheetId);
  const today = sheetQuery.data?.today;
  const floor = useFloor(sheetId);
  const charges = useLate(sheetId, today);
  const ready = [peopleQuery, claimsQuery, ratesQuery, sheetQuery, settingsQuery].every((q) => q.isSuccess && !q.isFetching);
  const exp = useMutation({
    mutationFn: () => getJson<VersionRow[]>(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions/rows`),
    onSuccess: (rows) => {
      const people = peopleQuery.data ?? [];
      const claims = claimsQuery.data ?? [];
      const lines = [['version', 'from', 'key', 'value', 'claims', 'due-total']];
      for (const v of rows) {
        let total = 0n;
        for (const id of v.claimIds) {
          const c = claims.find((x) => x.id === id);
          if (c === undefined) continue;
          const person = people.find((p) => p.id === c.personId);
          if (person === undefined || !counts(c, person, today)) continue;
          total += claimDue(c, person, ratesQuery.data, floor, charges) ?? 0n;
        }
        lines.push([String(v.version), v.from, v.key, v.value, String(v.claimIds.length), showHundredths(total)]);
      }
      const text = lines.map((l) => l.map(csvValue).join(',') + '\n').join('');
      const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
      const a = document.createElement('a');
      a.href = url;
      a.download = `policy-${sheetId}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    },
  });

  return (
    <>
      <button
        type="button"
        data-testid="export-policy"
        disabled={!ready || exp.isPending}
        onClick={() => {
          exp.reset();
          exp.mutate();
        }}
      >
        Export policy CSV
      </button>
      {exp.isError && (
        <span role="alert" data-testid="export-policy-error">
          {' '}
          The policy versions could not be exported.
        </span>
      )}
    </>
  );
}

/**
 * The sheet's policy versions: on "Show", one line per version, oldest first,
 * `<version> <from or start> <key>=<value> <count of claims whose policy version it is>`.
 * It reads the store; it records nothing.
 */
function PolicyVersions({ sheetId }: { sheetId: string; user: string }) {
  const show = useMutation({
    mutationFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions`),
  });

  return (
    <section>
      <h2>Policy versions</h2>
      <button
        type="button"
        data-testid="policy-show"
        disabled={show.isPending}
        onClick={() => {
          show.reset();
          show.mutate();
        }}
      >
        Show
      </button>{' '}
      <ExportPolicy sheetId={sheetId} />
      {show.isError && (
        <span role="alert" data-testid="policy-error">
          {' '}
          The policy versions could not be read.
        </span>
      )}
      <ol>
        {(show.data ?? []).map((line) => (
          <li key={line} data-testid="policy-line">
            {line}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 93, Component: PolicyVersions });
