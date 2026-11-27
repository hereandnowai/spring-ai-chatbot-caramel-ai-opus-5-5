import { fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { ThinkingBubble } from '../../src/components/ThinkingBubble';

function toggle(): HTMLElement {
  return screen.getByRole('button');
}

function region(): HTMLElement {
  const id = toggle().getAttribute('aria-controls');
  expect(id).toBeTruthy();
  const el = document.getElementById(id!);
  expect(el).not.toBeNull();
  return el!;
}

function expectInSync() {
  const expanded = toggle().getAttribute('aria-expanded') === 'true';
  if (expanded) {
    expect(region()).toBeVisible();
  } else {
    expect(region()).not.toBeVisible();
  }
}

describe('ThinkingBubble', () => {
  it('is expanded with a "Thinking…" label while streaming', () => {
    render(<ThinkingBubble text="Checking the limit" status="streaming" startedAt={1000} />);

    expect(toggle()).toHaveTextContent('Thinking…');
    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
    expect(region()).toBeVisible();
    expect(region()).toHaveTextContent('Checking the limit');
  });

  it('collapses with "Thought for N seconds" when thinking is done', () => {
    const { rerender } = render(<ThinkingBubble text="reason" status="streaming" startedAt={1000} />);
    rerender(<ThinkingBubble text="reason" status="done" startedAt={1000} endedAt={4000} />);

    expect(toggle()).toHaveTextContent('Thought for 3 seconds');
    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expect(region()).toHaveAttribute('hidden');
  });

  it('shows at least one second, in the singular', () => {
    render(<ThinkingBubble text="reason" status="done" startedAt={1000} endedAt={1400} />);

    expect(toggle()).toHaveTextContent('Thought for 1 second');
    expect(toggle()).not.toHaveTextContent('seconds');
  });

  it('shows "Stopped" when thinking was stopped', () => {
    render(<ThinkingBubble text="reason" status="stopped" startedAt={1000} />);

    expect(toggle()).toHaveTextContent('Stopped');
  });

  it('toggles with click, Enter, and Space, keeping aria-expanded in sync', async () => {
    const user = userEvent.setup();
    render(<ThinkingBubble text="reason" status="done" startedAt={1000} endedAt={4000} />);
    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expectInSync();

    await user.click(toggle());
    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
    expectInSync();

    toggle().focus();
    await user.keyboard('{Enter}');
    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expectInSync();

    await user.keyboard(' ');
    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
    expectInSync();
  });

  it('keeps a manually expanded bubble open when thinking finishes', async () => {
    const user = userEvent.setup();
    const { rerender } = render(<ThinkingBubble text="reason" status="streaming" startedAt={1000} />);

    await user.click(toggle());
    await user.click(toggle());
    rerender(<ThinkingBubble text="reason" status="done" startedAt={1000} endedAt={4000} />);

    expect(toggle()).toHaveAttribute('aria-expanded', 'true');
    expect(region()).toBeVisible();
  });

  it('keeps a manually collapsed bubble closed when thinking finishes', async () => {
    const user = userEvent.setup();
    const { rerender } = render(<ThinkingBubble text="reason" status="streaming" startedAt={1000} />);

    await user.click(toggle());
    rerender(<ThinkingBubble text="reason" status="done" startedAt={1000} endedAt={4000} />);

    expect(toggle()).toHaveAttribute('aria-expanded', 'false');
    expect(region()).not.toBeVisible();
  });

  it('is not a live region', () => {
    const { container } = render(<ThinkingBubble text="reason" status="streaming" startedAt={1000} />);

    const root = container.querySelector('section');
    expect(root).not.toBeNull();
    expect(root).toHaveAttribute('aria-live', 'off');
  });

  it('renders thinking as plain text, keeping line breaks', () => {
    const text = '<b>x</b> **y**\nline2';
    const { container } = render(<ThinkingBubble text={text} status="streaming" startedAt={1000} />);

    expect(container.querySelector('b')).toBeNull();
    expect(container.querySelector('strong')).toBeNull();
    expect(region().textContent).toBe(text);
  });

  describe('scroll', () => {
    /** jsdom has no layout, so give the region a fixed size and a writable scroll position. */
    function fakeLayout(el: HTMLElement, initialScrollTop: number) {
      let scrollTop = initialScrollTop;
      Object.defineProperty(el, 'scrollHeight', { configurable: true, value: 500 });
      Object.defineProperty(el, 'clientHeight', { configurable: true, value: 100 });
      Object.defineProperty(el, 'scrollTop', {
        configurable: true,
        get: () => scrollTop,
        set: (value: number) => {
          scrollTop = value;
        },
      });
    }

    it('keeps the newest text in view', () => {
      const { rerender } = render(<ThinkingBubble text="line 1" status="streaming" startedAt={1000} />);
      const el = region();
      fakeLayout(el, 400);

      rerender(<ThinkingBubble text={'line 1\nline 2'} status="streaming" startedAt={1000} />);

      expect(el.scrollTop).toBe(500);
    });

    it('stops following after the customer scrolls up', () => {
      const { rerender } = render(<ThinkingBubble text="line 1" status="streaming" startedAt={1000} />);
      const el = region();
      fakeLayout(el, 400);

      el.scrollTop = 0;
      fireEvent.scroll(el);
      rerender(<ThinkingBubble text={'line 1\nline 2'} status="streaming" startedAt={1000} />);

      expect(el.scrollTop).toBe(0);
    });
  });
});
