import { HomeMain } from '../../slots/defs/homeMain';
import { useCurrentUser, useSheetId } from '../session/session';
import { useSheet } from '../sheet/sheetQuery';
import { claimed, useClaims } from './claimsQuery';

// The sheet's claimed-total: everyone's claims added up.
function ClaimedTotal() {
  const [user] = useCurrentUser();
  const [sheetId] = useSheetId();
  const sheet = useSheet(sheetId, user);
  const claims = useClaims(sheetId, user, sheet.isSuccess);

  if (!user || !sheet.data) return null;

  return (
    <section data-testid="rollup">
      Claimed total: <strong data-testid="rollup-claimed-total">{claims.data ? claimed(claims.data) : ''}</strong>
      {claims.isError && <p role="alert">The claims could not be loaded.</p>}
    </section>
  );
}

export const contribution = HomeMain.fill({ order: 20, Component: ClaimedTotal });
