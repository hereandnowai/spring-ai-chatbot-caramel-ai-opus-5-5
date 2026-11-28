import { act, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../src/App';
import { clearConversation, streamChat } from '../src/api/chatClient';
import { me, register } from '../src/auth/authClient';
import type { AuthUser } from '../src/types/auth';

vi.mock('../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn() };
});

vi.mock('../src/api/chatClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../src/api/chatClient')>();
  return { ...actual, streamChat: vi.fn(), clearConversation: vi.fn() };
});

const ana: AuthUser = { id: 'id-1', email: 'ana@example.com' };
const MESSAGE_BOX = 'Ask a question about LLM inference';

describe('App (US1)', () => {
  beforeEach(() => {
    vi.mocked(me).mockReset();
    vi.mocked(register).mockReset();
    vi.mocked(streamChat).mockReset();
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockResolvedValue(undefined);
  });

  it('renders neither the sign-up form nor the chat while the session check runs', async () => {
    let answer: (user: AuthUser | null) => void = () => {};
    vi.mocked(me).mockReturnValue(new Promise((resolve) => (answer = resolve)));

    render(<App />);

    expect(screen.queryByRole('button', { name: 'Create account' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(MESSAGE_BOX)).not.toBeInTheDocument();
    await act(async () => answer(null));
  });

  it('shows the sign-up form and no chat to a visitor', async () => {
    vi.mocked(me).mockResolvedValue(null);

    render(<App />);

    expect(await screen.findByRole('button', { name: 'Create account' })).toBeInTheDocument();
    expect(screen.queryByLabelText(MESSAGE_BOX)).not.toBeInTheDocument();
  });

  it('switches to the chat after sign-up, without a reload', async () => {
    const user = userEvent.setup();
    vi.mocked(me).mockResolvedValue(null);
    vi.mocked(register).mockResolvedValue(ana);
    render(<App />);

    await user.type(await screen.findByLabelText('Email'), 'ana@example.com');
    await user.type(screen.getByLabelText('Password'), 'correct-horse-battery-staple-42');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByLabelText(MESSAGE_BOX)).toBeInTheDocument();
    expect(register).toHaveBeenCalledWith('ana@example.com', 'correct-horse-battery-staple-42');
    expect(screen.queryByRole('button', { name: 'Create account' })).not.toBeInTheDocument();
    expect(me).toHaveBeenCalledTimes(1);
  });

  it('shows the chat when the session is already signed in', async () => {
    vi.mocked(me).mockResolvedValue(ana);

    render(<App />);

    expect(await screen.findByLabelText(MESSAGE_BOX)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Create account' })).not.toBeInTheDocument();
  });
});
