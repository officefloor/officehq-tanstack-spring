import { downloadFile } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

/** Downloads the people of the sheet's whole tree (this sheet first, then the others by sheet id) as a CSV file built by the server. */
function ExportTree({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    void downloadFile(`/api/sheets/${encodeURIComponent(sheet)}/tree/export`, 'tree.csv');
  };
  return (
    <p>
      <button type="button" data-testid="export-tree" onClick={download}>
        Export tree people CSV
      </button>
    </p>
  );
}

export const contribution = SheetPanels.fill({ order: 89.01, Component: ExportTree });
