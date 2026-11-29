import { AppBar } from '../../slots/defs/appBar';
import { useSession } from '../session/session';
import { useSheetId } from '../sheet/sheet.slot';
import { useParent } from './settings';

// The sheet's parent sheet: the sheet whose rates it falls back on when a grade has no rate in force on a date on it
// (then the parent's parent, up to three levels up); nothing when it has none.
function SheetParent() {
  const session = useSession();
  const sheet = useSheetId();
  if (!session.data?.user || sheet === '') return null;
  return <ParentOf sheet={sheet} />;
}

function ParentOf({ sheet }: { sheet: string }) {
  const parent = useParent(sheet);
  return (
    <span>
      {' '}Parent: <strong data-testid="sheet-parent">{parent ?? ''}</strong>{' '}
    </span>
  );
}

export const contribution = AppBar.fill({ order: 22, Component: SheetParent });
