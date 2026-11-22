import { downloadFile } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';
import { poolsPath } from '../pools/pools';

/** Downloads the sheet's pools as a CSV file (built by the server; as of the screen's as-of date when one is set). */
function ExportPools({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    void downloadFile(`${poolsPath(sheet)}/export`, 'pools.csv');
  };
  return (
    <p>
      <button type="button" data-testid="export-pools" onClick={download}>
        Export pools CSV
      </button>
    </p>
  );
}

export const contribution = SheetPanels.fill({ order: 6.71, Component: ExportPools });
