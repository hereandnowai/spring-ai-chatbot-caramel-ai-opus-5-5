import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';
import { Composer } from '../../src/components/Composer';

/**
 * The composer is controlled by `useChat`, so a draft survives an expired session (FR-015,
 * research A-18): it shows `value`, reports typing through `onChange`, and never clears itself.
 */
describe('Composer (controlled)', () => {
  it('shows the value prop', () => {
    render(<Composer disabled={false} value="kept draft" onChange={() => {}} onSend={() => {}} />);

    expect(screen.getByRole('textbox')).toHaveValue('kept draft');
  });

  it('calls onChange with the new text on typing', async () => {
    const onChange = vi.fn();
    function Harness() {
      const [value, setValue] = useState('');
      return (
        <Composer
          disabled={false}
          value={value}
          onChange={(text) => {
            onChange(text);
            setValue(text);
          }}
          onSend={() => {}}
        />
      );
    }
    render(<Harness />);

    await userEvent.type(screen.getByRole('textbox'), 'hi');

    expect(onChange).toHaveBeenLastCalledWith('hi');
    expect(screen.getByRole('textbox')).toHaveValue('hi');
  });

  it('calls onSend with the value on submit and does not clear the text itself', async () => {
    const onSend = vi.fn();
    const onChange = vi.fn();
    render(<Composer disabled={false} value="why a 429?" onChange={onChange} onSend={onSend} />);

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(onSend).toHaveBeenCalledWith('why a 429?');
    expect(onChange).not.toHaveBeenCalled();
    expect(screen.getByRole('textbox')).toHaveValue('why a 429?');
  });

  it('does not send a blank value and says why', async () => {
    const onSend = vi.fn();
    render(<Composer disabled={false} value="   " onChange={() => {}} onSend={onSend} />);

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(onSend).not.toHaveBeenCalled();
    expect(screen.getByRole('alert')).toHaveTextContent('Type a question before sending.');
  });

  it('does not send while disabled', async () => {
    const onSend = vi.fn();
    render(<Composer disabled value="hello" onChange={() => {}} onSend={onSend} />);

    await userEvent.click(screen.getByRole('button', { name: 'Send' }));

    expect(onSend).not.toHaveBeenCalled();
  });
});
