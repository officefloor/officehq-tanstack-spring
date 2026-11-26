import { SheetBody } from '../../slots/defs/sheetBody';
import { holdsOf, usePeople } from '../people/usePeople';
import { claimed, useClaims } from './useClaims';

// The sheet's claimed-total: everyone's claims added up, corrections left out.
function ClaimedTotal({ sheetId }: { sheetId: string; user: string }) {
  const claims = useClaims(sheetId);
  const people = usePeople(sheetId);
  return (
    <section data-testid="claims-rollup">
      <p>
        Claimed total: <strong data-testid="rollup-claimed-total">{claimed(claims.data ?? [], holdsOf(people.data))}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 20, Component: ClaimedTotal });
