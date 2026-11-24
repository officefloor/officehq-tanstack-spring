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
    </section>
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
