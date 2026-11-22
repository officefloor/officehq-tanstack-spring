import { downloadFile } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { periodsPath } from '../periods/periods';

/** Downloads each person's period figures (due-total and carried, as the rows show them) as a CSV file built by the server. */
function ExportPeriods({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    void downloadFile(`${periodsPath(sheet)}/export`, 'periods.csv');
  };
  return (
    <p>
      <button type="button" data-testid="export-periods" onClick={download}>
        Export period figures CSV
      </button>
    </p>
  );
}

export const contribution = SheetPanels.fill({ order: 7.01, Component: ExportPeriods });
