import { act, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import App from '../src/App';
import { clearConversation, streamChat } from '../src/api/chatClient';
import { logout, me, register } from '../src/auth/authClient';
import type { AuthUser } from '../src/types/auth';

vi.mock('../src/auth/authClient', async (importOriginal) => {
  const actual = await importOriginal<typeof import('../src/auth/authClient')>();
  return { ...actual, me: vi.fn(), register: vi.fn(), logout: vi.fn() };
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
    vi.mocked(logout).mockReset();
    vi.mocked(logout).mockResolvedValue(undefined);
    vi.mocked(streamChat).mockReset();
    vi.mocked(clearConversation).mockReset();
    vi.mocked(clearConversation).mockResolvedValue(undefined);
  });

  it('renders neither the sign-up form nor the chat while the session check runs', async () => {
    let answer: (user: AuthUser | null) => void = () => {};
    vi.mocked(me).mockReturnValue(new Promise((resolve) => (answer = resolve)));

    render(<App />);

    expect(screen.queryByRole('button', { name: 'Create account' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Sign in' })).not.toBeInTheDocument();
    expect(screen.queryByLabelText(MESSAGE_BOX)).not.toBeInTheDocument();
    await act(async () => answer(null));
  });

  it('shows the sign-in form and no chat to a visitor', async () => {
    vi.mocked(me).mockResolvedValue(null);

    render(<App />);

    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Create an account' })).toBeInTheDocument();
    expect(screen.queryByLabelText(MESSAGE_BOX)).not.toBeInTheDocument();
  });

  it('switches to the chat after sign-up, without a reload', async () => {
    const user = userEvent.setup();
    vi.mocked(me).mockResolvedValue(null);
    vi.mocked(register).mockResolvedValue(ana);
    render(<App />);

    await user.click(await screen.findByRole('button', { name: 'Create an account' }));
    await user.type(screen.getByLabelText('Email'), 'ana@example.com');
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
  describe('sign-out (US2, FR-033)', () => {
    it('shows the email and a "Sign out" button beside "New chat" when signed in', async () => {
      vi.mocked(me).mockResolvedValue(ana);

      render(<App />);

      const newChat = await screen.findByRole('button', { name: 'New chat' });
      const header = newChat.closest('header');
      expect(header).not.toBeNull();
      expect(within(header as HTMLElement).getByText('ana@example.com')).toBeInTheDocument();
      expect(within(header as HTMLElement).getByRole('button', { name: 'Sign out' })).toBeInTheDocument();
    });

    it('after "Sign out", the sign-in form replaces the chat and no earlier message text remains', async () => {
      const user = userEvent.setup();
      vi.mocked(me).mockResolvedValue(ana);
      vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
        onEvent({ type: 'token', text: 'Use the streaming endpoint.' });
        onEvent({ type: 'done' });
      });
      render(<App />);

      await user.type(await screen.findByLabelText(MESSAGE_BOX), 'How do I stream a reply?');
      await user.click(screen.getByRole('button', { name: 'Send' }));
      expect(await screen.findByText('Use the streaming endpoint.')).toBeInTheDocument();

      await user.click(screen.getByRole('button', { name: 'Sign out' }));

      expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument();
      expect(screen.queryByLabelText(MESSAGE_BOX)).not.toBeInTheDocument();
      expect(document.body).not.toHaveTextContent('How do I stream a reply?');
      expect(document.body).not.toHaveTextContent('Use the streaming endpoint.');
      expect(document.body).not.toHaveTextContent('ana@example.com');
    });

    it('sign-out clears the current conversation on the server before logging out', async () => {
      const user = userEvent.setup();
      vi.mocked(me).mockResolvedValue(ana);
      const calls: string[] = [];
      vi.mocked(clearConversation).mockImplementation(async (id: string) => {
        calls.push(`clear:${id}`);
      });
      vi.mocked(logout).mockImplementation(async () => {
        calls.push('logout');
      });
      vi.mocked(streamChat).mockImplementation(async ({ onEvent }) => {
        onEvent({ type: 'token', text: 'ok' });
        onEvent({ type: 'done' });
      });
      render(<App />);

      await user.type(await screen.findByLabelText(MESSAGE_BOX), 'hello');
      await user.click(screen.getByRole('button', { name: 'Send' }));
      await screen.findByText('ok');
      const conversationId = vi.mocked(streamChat).mock.calls[0][0].conversationId;

      await user.click(screen.getByRole('button', { name: 'Sign out' }));

      await waitFor(() => expect(calls).toEqual([`clear:${conversationId}`, 'logout']));
    });
  });
});
