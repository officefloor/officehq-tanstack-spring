import { SheetPanels } from '../../slots/defs/sheetPanels';
import { useDues } from '../due/due';
import { usePeriods } from '../periods/periods';

/**
 * The classic summary, shown beside the summary: per period, its due-total counting each claim by
 * its status now (a closed period shows the figure fixed when it closed); and the sheet's due-total
 * with no trimming (everyone's due-total added up). Both figures are worked out by the server.
 */
function ClassicSummary({ sheet }: { user: string; sheet: string }) {
  const dues = useDues(sheet);
  const periods = usePeriods(sheet);

  return (
    <section data-testid="classic-summary">
      <h2>Classic summary</h2>
      <table>
        <thead>
          <tr>
            <th>Period</th>
            <th>Due total</th>
          </tr>
        </thead>
        <tbody>
          {(periods.data ?? []).map((p) => (
            <tr key={p.id} data-testid={`classic-period-${p.name}`}>
              <td>{p.name}</td>
              <td data-testid={`classic-period-${p.name}-due-total`}>
                {dues.data ? (dues.data.classicPeriods?.[p.name] ?? '0.00') : ''}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      <p>
        Due total: <strong data-testid="classic-due-total">{dues.data ? dues.data.classicTotal : ''}</strong>
      </p>
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 31, Component: ClassicSummary });
