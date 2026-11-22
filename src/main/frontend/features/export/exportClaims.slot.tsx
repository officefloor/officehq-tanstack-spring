import { PeopleTools } from '../../slots/defs/personRow';

/** Downloads the sheet's claims as a CSV file (built by the server from what the store holds now). */
function ExportClaims({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    const a = document.createElement('a');
    a.href = `/api/sheets/${encodeURIComponent(sheet)}/claims/export`;
    a.download = 'claims.csv';
    document.body.appendChild(a);
    a.click();
    a.remove();
  };
  return (
    <button type="button" data-testid="export-claims" onClick={download}>
      Export claims CSV
    </button>
  );
}

export const contribution = PeopleTools.fill({ order: 21, Component: ExportClaims });
