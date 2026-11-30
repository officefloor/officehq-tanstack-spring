import { useState } from 'react';
import { SheetBody } from '../../slots/defs/sheetBody';
import { useTreeSearch } from './treeSearch';
import { Fig } from '../locale/Fig';
import { nameWithGrade } from '../people/people';

/** The tree search: a text box and a button listing, over this sheet and every other sheet of its
 *  tree, each person whose name or an alias contains the text, as `<sheet> <name> (<grade>) <due-total>`. */
function TreeSearch({ sheet }: { sheet: string }) {
  const search = useTreeSearch(sheet);
  const [text, setText] = useState('');
  return (
    <section data-testid="tree-search">
      <h2>Search the tree</h2>
      <form
        onSubmit={(e) => {
          e.preventDefault();
          search.reset();
          search.mutate(text);
        }}
      >
        <label>
          Name{' '}
          <input
            data-testid="search-name"
            size={20}
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              search.reset();
            }}
          />
        </label>{' '}
        <button type="submit" data-testid="search" disabled={search.isPending}>
          Search
        </button>{' '}
        Found <strong data-testid="search-count"><Fig>{search.data ? search.data.length : ''}</Fig></strong>
        {search.isError && <p data-testid="search-error">Could not search.</p>}
      </form>
      <ol data-testid="search-lines">
        {(search.data ?? []).map((f, i) => (
          <li key={i} data-testid="search-line">
            {`${f.sheet} ${nameWithGrade(f.name, f.grade)} ${f.dueTotal}`}
          </li>
        ))}
      </ol>
    </section>
  );
}

export const contribution = SheetBody.fill({ order: 39, Component: TreeSearch });
