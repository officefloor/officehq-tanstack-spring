import { PeopleTools } from '../../slots/defs/personRow';
import { peoplePath } from '../people/people';

/** Downloads the sheet's people as a CSV file (built by the server from what the store holds now). */
function ExportPeople({ sheet }: { user: string; sheet: string }) {
  const download = () => {
    const a = document.createElement('a');
    a.href = `${peoplePath(sheet)}/export`;
    a.download = 'people.csv';
    document.body.appendChild(a);
    a.click();
    a.remove();
  };
  return (
    <button type="button" data-testid="export-people" onClick={download}>
      Export CSV
    </button>
  );
}

export const contribution = PeopleTools.fill({ order: 20, Component: ExportPeople });
