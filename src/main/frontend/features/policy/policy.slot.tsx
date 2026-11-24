import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson, getText } from '../../api/http';
import { saveCsv } from '../export/export.slot';
import { ClaimRow } from '../../slots/defs/claimRow';
import { SheetMain } from '../../slots/defs/sheetMain';
import type { Claim } from '../claims/claims';
import type { Person } from '../people/people';
import { policyVersionOn, useSettings } from '../roles/roles';

/** The sheet's current policy version: how many changes have been made to its policy settings. */
function PolicyVersion({ sheetId }: { sheetId: string; user: string }) {
  const settings = useSettings(sheetId);
  return (
    <section data-testid="policy-rollup">
      <p>
        Policy version: <strong data-testid="policy-version">{settings.data?.policyVersion ?? 0}</strong>
      </p>
      <PolicyVersions sheetId={sheetId} />
      <ExportPolicy sheetId={sheetId} />
    </section>
  );
}

/** One policy version: its number, from-date (null: counts always), the key changed, the value
 *  it was set to (null when not recorded) and how many claims have it as their policy version. */
type VersionCount = { number: number; from: string | null; key: string; value: string | null; claims: number };

/** The sheet's policy versions, oldest first, one line each: read afresh each time Show is pressed. */
function PolicyVersions({ sheetId }: { sheetId: string }) {
  const [shown, setShown] = useState(0);
  const versions = useQuery({
    queryKey: ['sheet', sheetId, 'policy-versions', shown],
    queryFn: () => getJson<VersionCount[]>(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions`),
    enabled: shown > 0,
    staleTime: 0,
    gcTime: 0,
  });
  return (
    <div>
      <button type="button" data-testid="policy-show" onClick={() => setShown((n) => n + 1)}>
        Show policy versions
      </button>
      {shown > 0 && versions.data && (
        <ul>
          {versions.data.map((v) => (
            <li key={v.number} data-testid="policy-line">
              {`${v.number} ${v.from ?? 'start'} ${v.key}=${v.value ?? ''} ${v.claims}`}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

/** Downloads the sheet's policy versions as CSV, as the server builds them from the store: one
 *  line per version with its claims' count and the due of those that count, added up. */
function ExportPolicy({ sheetId }: { sheetId: string }) {
  const download = async () => {
    const csv = await getText(`/api/sheets/${encodeURIComponent(sheetId)}/policy-versions/export`);
    saveCsv(csv, `policy-${sheetId}.csv`);
  };
  return (
    <button type="button" data-testid="export-policy" onClick={() => void download()}>
      Export policy versions (CSV)
    </button>
  );
}

/** The policy version in force on a claim's date. */
function ClaimPolicy({ sheetId, claim }: { sheetId: string; user: string; person: Person; claim: Claim }) {
  const settings = useSettings(sheetId);
  return (
    <span>
      policy <span data-testid="claim-policy">{policyVersionOn(settings.data, claim.date)}</span>
    </span>
  );
}

export const contributions = [
  SheetMain.fill({ order: 27, Component: PolicyVersion }),
  ClaimRow.fill({ order: 11, Component: ClaimPolicy }),
];
