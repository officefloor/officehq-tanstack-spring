import { SheetPanels } from '../../slots/defs/sheetPanels';
import { poolsPath } from '../pools/pools';

/** Downloads the sheet's pools as a CSV file (built by the server from what the store holds now). */
function ExportPools({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    const a = document.createElement('a');
    a.href = `${poolsPath(sheet)}/export`;
    a.download = 'pools.csv';
    document.body.appendChild(a);
    a.click();
    a.remove();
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
