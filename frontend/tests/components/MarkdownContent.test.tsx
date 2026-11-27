import { fireEvent, render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MarkdownContent } from '../../src/components/MarkdownContent';

describe('formatting', () => {
  it('renders a heading', () => {
    const { container } = render(<MarkdownContent source="## Title" />);

    const heading = container.querySelector('h2');
    expect(heading).not.toBeNull();
    expect(heading).toHaveTextContent('Title');
  });

  it('renders an ordered list', () => {
    const { container } = render(<MarkdownContent source={'1. a\n2. b'} />);

    const list = container.querySelector('ol');
    expect(list).not.toBeNull();
    expect(list!.querySelectorAll('li')).toHaveLength(2);
  });

  it('renders an unordered list', () => {
    const { container } = render(<MarkdownContent source={'- a\n- b'} />);

    const list = container.querySelector('ul');
    expect(list).not.toBeNull();
    expect(list!.querySelectorAll('li')).toHaveLength(2);
  });

  it('renders a GFM table inside the scroll wrapper', () => {
    const source = '| Model | Limit |\n| --- | --- |\n| gemma | 60 |';
    const { container } = render(<MarkdownContent source={source} />);

    const table = container.querySelector('table');
    expect(table).not.toBeNull();
    expect(table!.parentElement).toHaveClass('markdown__table-wrap');
    expect(table!.parentElement!.tagName).toBe('DIV');
    expect(container.querySelector('th')).toHaveTextContent('Model');
    expect(container.querySelector('td')).toHaveTextContent('gemma');
  });

  it('renders inline code', () => {
    const { container } = render(<MarkdownContent source="Use `x` here" />);

    const code = container.querySelector('code');
    expect(code).not.toBeNull();
    expect(code).toHaveTextContent('x');
    expect(code!.closest('pre')).toBeNull();
  });

  it('renders a fenced code block as pre > code', () => {
    const { container } = render(<MarkdownContent source={'```js\nconst a = 1;\n```'} />);

    const code = container.querySelector('pre > code');
    expect(code).not.toBeNull();
    expect(code).toHaveTextContent('const a = 1;');
  });

  it('renders strong text', () => {
    const { container } = render(<MarkdownContent source="**b**" />);

    expect(container.querySelector('strong')).toHaveTextContent('b');
  });

  it('renders an unclosed fence as a code block without throwing (FR-021)', () => {
    const { container } = render(<MarkdownContent source={'```js\nconst a = 1'} />);

    const pre = container.querySelector('pre');
    expect(pre).not.toBeNull();
    expect(pre).toHaveTextContent('const a = 1');
  });

  it('wraps the output in the markdown container', () => {
    const { container } = render(<MarkdownContent source="text" />);

    expect(container.firstElementChild).toHaveClass('markdown');
  });
});

describe('safety', () => {
  it.each([
    ['[docs](https://example.com/docs)', 'https://example.com/docs', 'docs'],
    ['[mail](mailto:help@example.com)', 'mailto:help@example.com', 'mail'],
  ])('renders the allowed link %s as a safe new-tab link (FR-018)', (source, href, text) => {
    const { container } = render(<MarkdownContent source={source} />);

    const links = container.querySelectorAll('a');
    expect(links).toHaveLength(1);
    expect(links[0]).toHaveAttribute('href', href);
    expect(links[0]).toHaveAttribute('target', '_blank');
    expect(links[0]).toHaveAttribute('rel', 'noopener noreferrer');
    expect(links[0]).toHaveTextContent(text);
  });

  it.each([
    ['[x](javascript:alert(1))', 'x'],
    ['[d](data:text/html,hi)', 'd'],
    ['[r](/relative/path)', 'r'],
  ])('renders the disallowed link %s as plain text (FR-018)', (source, text) => {
    const { container } = render(<MarkdownContent source={source} />);

    expect(container.querySelector('a')).toBeNull();
    expect(container.textContent).toContain(text);
  });

  it('renders an image with an allowed address as a safe link, never an img (FR-020)', () => {
    const { container } = render(
      <MarkdownContent source="![alt text](https://example.com/x.png)" />,
    );

    expect(container.querySelector('img')).toBeNull();
    const links = container.querySelectorAll('a');
    expect(links).toHaveLength(1);
    expect(links[0]).toHaveTextContent('alt text');
    expect(links[0]).toHaveAttribute('href', 'https://example.com/x.png');
    expect(links[0]).toHaveAttribute('target', '_blank');
    expect(links[0]).toHaveAttribute('rel', 'noopener noreferrer');
  });

  it('renders an image with a disallowed address as its alt text only (FR-020)', () => {
    const { container } = render(<MarkdownContent source="![alt](javascript:alert(1))" />);

    expect(container.querySelector('img')).toBeNull();
    expect(container.querySelector('a')).toBeNull();
    expect(container.textContent).toContain('alt');
  });

  it.each([
    'before <img src=x onerror=alert(1)> after',
    '<script>alert(1)</script>',
  ])('shows raw HTML %s as literal text (FR-019, SC-004)', (source) => {
    const { container } = render(<MarkdownContent source={source} />);

    expect(container.querySelectorAll('img')).toHaveLength(0);
    expect(container.querySelectorAll('script')).toHaveLength(0);
    expect(container.textContent).toContain(source);
  });
});

describe('copy', () => {
  const SOURCE = "```python\nprint('hi')\nx = 1\n```";

  function setClipboard(value: unknown) {
    Object.defineProperty(navigator, 'clipboard', { configurable: true, value });
  }

  afterEach(() => {
    setClipboard(undefined);
  });

  it('renders a native Copy button on each code block (FR-017)', () => {
    render(<MarkdownContent source={SOURCE} />);

    const button = screen.getByRole('button', { name: 'Copy' });
    expect(button.tagName).toBe('BUTTON');
    expect(button).toHaveAttribute('type', 'button');
  });

  it('copies exactly the code, without fence, language, or trailing newline (SC-010)', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    setClipboard({ writeText });
    render(<MarkdownContent source={SOURCE} />);

    fireEvent.click(screen.getByRole('button', { name: 'Copy' }));

    expect(writeText).toHaveBeenCalledTimes(1);
    expect(writeText).toHaveBeenCalledWith("print('hi')\nx = 1");
    expect(await screen.findByRole('button', { name: 'Copied' })).toBeInTheDocument();
  });

  it('shows "Copy failed" when the clipboard rejects', async () => {
    setClipboard({ writeText: vi.fn().mockRejectedValue(new Error('denied')) });
    render(<MarkdownContent source={SOURCE} />);

    fireEvent.click(screen.getByRole('button', { name: 'Copy' }));

    expect(await screen.findByRole('button', { name: 'Copy failed' })).toBeInTheDocument();
  });

  it('shows "Copy failed" when the clipboard API is missing', async () => {
    setClipboard(undefined);
    render(<MarkdownContent source={SOURCE} />);

    fireEvent.click(screen.getByRole('button', { name: 'Copy' }));

    expect(await screen.findByRole('button', { name: 'Copy failed' })).toBeInTheDocument();
  });
});
