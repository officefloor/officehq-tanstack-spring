import { HomePage } from '../../slots/defs/homePage';
import { useSearchParam } from '../../url/useSearchParam';
import { SORT_KEYS, SORT_PARAM, asSortKey } from './sort';

// The people list's sort: added (list order) when the screen is first opened; it lives in the URL, so it belongs to
// this screen alone and loading a sheet leaves it as it is.
function SortPeople() {
  const [key, setKey] = useSearchParam(SORT_PARAM, asSortKey);
  return (
    <p>
      <label>
        Sort by{' '}
        <select data-testid="sort-by" value={key}
                onChange={(e) => setKey(e.target.value === 'added' ? undefined : asSortKey(e.target.value))}>
          {SORT_KEYS.map((k) => <option key={k} value={k}>{k}</option>)}
        </select>
      </label>
    </p>
  );
}

export const contribution = HomePage.fill({ order: 19.5, Component: SortPeople });
