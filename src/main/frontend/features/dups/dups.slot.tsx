import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { claimsRootKey } from '../claims/claims';

/** A group of duplicate claims: a person, date and amount with two or more claims. */
type Duplicate = { name: string; date: string; amount: string; count: number };

/** Under claimsRootKey (so under sheetKey): any claim change and every re-load re-reads it. */
const dupsKey = (sheet: string) => [...claimsRootKey(sheet), 'duplicates'] as const;

/**
 * The duplicate claims: for each person, date and amount with two or more claims (VOID and DELETED
 * left out), one line `<name> <date> <amount> x<count>`; people in list order, then date, then amount.
 */
function DuplicateClaims({ sheet }: { user: string; sheet: string }) {
  const [shown, setShown] = useState(false);
  const dups = useQuery({
    queryKey: dupsKey(sheet),
    queryFn: () => getJson<Duplicate[]>(`/api/sheets/${encodeURIComponent(sheet)}/duplicates`),
  });

  return (
    <section data-testid="dups">
      <button
        type="button"
        data-testid="dups-show"
        onClick={() => {
          setShown(true);
          void dups.refetch();
        }}
      >
        Show duplicate claims
      </button>
      {shown && (
        <ul>
          {(dups.data ?? []).map((d) => (
            <li key={`${d.name}|${d.date}|${d.amount}`} data-testid="dup-line">
              {`${d.name} ${d.date} ${d.amount} x${d.count}`}
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 50, Component: DuplicateClaims });
