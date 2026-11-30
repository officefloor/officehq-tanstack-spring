import { useState } from 'react';
import { PersonRow } from '../../slots/defs/personRow';
import { useRowAction } from './rowAction';
import { useTransferPerson } from './people';

/** The entry of another sheet's id and the button that transfer this person there (a steward's
 *  action). A person already on the other sheet by one of their names or aliases is merged into.
 *  A transfer by anyone but a steward, of a retired person, to this sheet itself, or clashing with
 *  a contact on the other sheet, is refused with the row's error. */
function PersonTransfer({ sheet, personId }: { sheet: string; personId: number }) {
  const transfer = useTransferPerson(sheet, personId);
  const [to, setTo] = useState('');
  const [invalid, setInvalid] = useState(false);
  const changed = () => {
    setInvalid(false);
    transfer.reset();
  };
  const acted = useRowAction(personId, changed);
  return (
    <td>
      <input
        data-testid="person-transfer-to"
        placeholder="Transfer to sheet…"
        value={to}
        onChange={(e) => {
          setTo(e.target.value);
          changed();
        }}
      />{' '}
      <button
        type="button"
        data-testid="person-transfer"
        disabled={transfer.isPending}
        onClick={() => {
          acted();
          if (to.trim() === '') {
            setInvalid(true);
            return;
          }
          transfer.mutate(to.trim());
        }}
      >
        Transfer
      </button>
      {(invalid || transfer.isError) && (
        <p data-testid="person-error">
          {invalid ? 'Give the id of the sheet to transfer to.' : 'Could not transfer the person.'}
        </p>
      )}
    </td>
  );
}

export const contribution = PersonRow.fill({ order: 48, Component: PersonTransfer });
