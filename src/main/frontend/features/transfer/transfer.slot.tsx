import { useState } from 'react';
import { HttpError } from '../../api/http';
import { useSubmitOnce } from '../../query/useSubmitOnce';
import { PersonHead, PersonRow } from '../../slots/defs/personRow';
import { usePersonRowAction } from '../people/usePersonRowAction';
import { useTransferPerson } from './useTransferPerson';

function TransferHead() {
  return <th>Transfer</th>;
}

/**
 * The control that transfers the person to another sheet named by id: once transferred they leave
 * the list. A refused transfer (not a steward, retired, this sheet, a name, alias or contact already
 * there) shows the person's error, which the next edit or press clears.
 */
function PersonTransfer({ sheetId, personId }: { sheetId: string; personId: number }) {
  const transfer = useTransferPerson(sheetId, personId);
  const transferOnce = useSubmitOnce(transfer);
  const touchRow = usePersonRowAction(sheetId, personId, transfer.reset);
  const [toSheet, setToSheet] = useState('');
  return (
    <td data-testid="person-transferring">
      <input
        data-testid="person-transfer-to"
        placeholder="Sheet id"
        value={toSheet}
        onChange={(e) => {
          setToSheet(e.target.value);
          transfer.reset();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          touchRow();
          transferOnce(toSheet);
        }}
      >
        Transfer
      </button>
      {transfer.isError && (
        <p role="alert" data-testid="person-error">
          {transfer.error instanceof HttpError && transfer.error.status === 403
            ? 'Only a steward may transfer people.'
            : 'The person could not be transferred to that sheet.'}
        </p>
      )}
    </td>
  );
}

export const contributions = [
  PersonHead.fill({ order: 96, Component: TransferHead }),
  PersonRow.fill({ order: 96, Component: PersonTransfer }),
];
