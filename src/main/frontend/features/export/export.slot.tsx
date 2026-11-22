import { downloadFile } from '../../api/http';
import { PeopleTools } from '../../slots/defs/personRow';
import { peoplePath } from '../people/people';

/** Downloads the sheet's people as a CSV file (built by the server; as of the screen's as-of date, and with its preview figures, when set). */
function ExportPeople({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    void downloadFile(`${peoplePath(sheet)}/export`, 'people.csv');
  };
  return (
    <button type="button" data-testid="export-people" onClick={download}>
      Export CSV
    </button>
  );
}

export const contribution = PeopleTools.fill({ order: 20, Component: ExportPeople });
