import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { SessionCheck } from '../../src/components/SessionCheck';

/** FR-034, US3 scenario 4: the session check on load, and its retry when it cannot be made. */
describe('SessionCheck', () => {
  it('without an error, shows only "Checking your session…" in one status element', () => {
    const { container } = render(<SessionCheck error={null} onRetry={() => {}} />);

    const statuses = screen.getAllByRole('status');
    expect(statuses).toHaveLength(1);
    expect(statuses[0]).toHaveTextContent('Checking your session…');
    expect(container).toHaveTextContent(/^Checking your session…$/);
    expect(screen.queryByRole('button')).toBeNull();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(screen.queryByRole('textbox')).toBeNull();
  });

  it('with an error, shows the message and a "Try again" button that calls onRetry', async () => {
    const onRetry = vi.fn();
    render(<SessionCheck error="We could not check your session." onRetry={onRetry} />);

    expect(screen.getByRole('alert')).toHaveTextContent('We could not check your session.');
    expect(screen.queryByText('Checking your session…')).toBeNull();

    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));

    expect(onRetry).toHaveBeenCalledTimes(1);
  });
});
