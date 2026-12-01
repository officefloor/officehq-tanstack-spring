import { useGradeCodes } from '../grades/grades';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useConsolidated } from './consolidated';
import { Fig } from '../locale/Fig';
import type { ClaimStatus } from '../claims/claims';

/** Every status a claim can be shown in, as the consolidated figures list them. */
const STATUSES: ClaimStatus[] = ['DRAFT', 'OPEN', 'PENDING', 'SETTLED', 'VOID', 'REVIEW'];

/** The sheet's consolidated figures, over it and all its descendants; a sheet with no children
 *  shows its own figures here. */
function ConsolidatedFigures({ sheet }: { sheet: string }) {
  const sheetGrades = useGradeCodes(sheet);
  const figures = useConsolidated(sheet);
  const data = figures.data;
  // the sheet's grades, then any other grade a sheet below it has someone on
  const grades = [...sheetGrades, ...Object.keys(data?.gradeDueTotals ?? {}).filter((g) => !sheetGrades.includes(g))];
  return (
    <section data-testid="consolidated">
      Consolidated: people <strong data-testid="consolidated-people-count"><Fig>{data ? data.people : ''}</Fig></strong>{' '}
      due total <strong data-testid="consolidated-due-total"><Fig>{data ? data.dueTotal : ''}</Fig></strong>{' '}
      overdue total <strong data-testid="consolidated-overdue-total"><Fig>{data ? data.overdueTotal : ''}</Fig></strong>{' '}
      settled total <strong data-testid="consolidated-settled-total"><Fig>{data ? data.settledTotal : ''}</Fig></strong>{' '}
      open total <strong data-testid="consolidated-open-total"><Fig>{data ? data.openTotal : ''}</Fig></strong>{' '}
      cut total <strong data-testid="consolidated-cut-total"><Fig>{data ? data.cutTotal : ''}</Fig></strong>
      <table data-testid="consolidated-grades">
        <tbody>
          {grades.map((g) => (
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
