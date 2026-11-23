import { useState } from 'react';
import { downloadFile, getJson } from '../../api/http';
import { SheetPanels } from '../../slots/defs/sheetPanels';

/** One policy version: its number, from-date (null: from the start), the change that made it and its claim count. */
type PolicyVersion = { version: number; from: string | null; key: string; value: string; claims: number };

const policyVersionsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/policy-versions`;

/**
 * The policy viewer: on demand, the sheet's policy versions, oldest first, one line each as
 * `<version> <from or start> <key>=<value> <count of claims whose policy version it is>`.
 * Each press re-reads the store.
 */
function PolicyViewer({ sheet }: { user: string; sheet: string }) {
  const [shown, setShown] = useState<{ sheet: string; versions: PolicyVersion[] } | null>(null);
  const [error, setError] = useState('');

  const show = () => {
    setError('');
    getJson<PolicyVersion[]>(policyVersionsPath(sheet))
      .then((versions) => setShown({ sheet, versions }))
      .catch(() => setError('The policy versions could not be read.'));
  };

  const versions = shown && shown.sheet === sheet ? shown.versions : [];

  return (
    <section data-testid="policy-panel">
      <h2>Policy versions</h2>
      <button type="button" data-testid="policy-show" onClick={show}>
        Show policy versions
      </button>
      <button
        type="button"
        data-testid="export-policy"
        onClick={() => void downloadFile(`${policyVersionsPath(sheet)}/export`, 'policy.csv')}
      >
        Export policy versions CSV
      </button>
      <ul>
        {versions.map((v) => (
          <li key={v.version} data-testid="policy-line">
            {`${v.version} ${v.from ?? 'start'} ${v.key}=${v.value} ${v.claims}`}
          </li>
        ))}
      </ul>
      {error && (
        <p role="alert" data-testid="policy-error">
          {error}
        </p>
      )}
    </section>
  );
}

export const contribution = SheetPanels.fill({ order: 6.6, Component: PolicyViewer });
