import { downloadFile } from '../../api/http';
import { PeopleTools } from '../../slots/defs/personRow';

/** Downloads the sheet's claims as a CSV file (built by the server; as of the screen's as-of date, and with its preview figures, when set). */
function ExportClaims({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    void downloadFile(`/api/sheets/${encodeURIComponent(sheet)}/claims/export`, 'claims.csv');
  };
  return (
    <button type="button" data-testid="export-claims" onClick={download}>
      Export claims CSV
    </button>
  );
}

export const contribution = PeopleTools.fill({ order: 21, Component: ExportClaims });
