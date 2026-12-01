import { SheetBody } from '../../slots/defs/sheetBody';
import { useConsolidated } from './consolidated';
import { Fig } from '../locale/Fig';
import { GRADES } from '../people/people';
import type { ClaimStatus } from '../claims/claims';

/** Every status a claim can be shown in, as the consolidated figures list them. */
const STATUSES: ClaimStatus[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'];

/** The sheet's consolidated figures, over it and all its descendants; a sheet with no children
 *  shows its own figures here. */
function ConsolidatedFigures({ sheet }: { sheet: string }) {
  const figures = useConsolidated(sheet);
  const data = figures.data;
  return (
    <section data-testid="consolidated">
      Consolidated: people <strong data-testid="consolidated-people-count"><Fig>{data ? data.people : ''}</Fig></strong>{' '}
      due total <strong data-testid="consolidated-due-total"><Fig>{data ? data.dueTotal : ''}</Fig></strong>{' '}
      overdue total <strong data-testid="consolidated-overdue-total"><Fig>{data ? data.overdueTotal : ''}</Fig></strong>
      <table data-testid="consolidated-grades">
        <tbody>
          {GRADES.map((g) => (
            <tr key={g}>
              <td>Grade {g}</td>
              <td>
                Due <span data-testid={`consolidated-grade-${g}-due-total`}><Fig>{data ? (data.gradeDueTotals[g] ?? '0.00') : ''}</Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <table data-testid="consolidated-statuses">
        <tbody>
          {STATUSES.map((s) => (
            <tr key={s}>
              <td>{s}</td>
              <td>
                <span data-testid={`consolidated-status-${s}-count`}><Fig>{data ? (data.statusCounts[s] ?? 0) : ''}</Fig></span>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 0.5, Component: ConsolidatedFigures });
