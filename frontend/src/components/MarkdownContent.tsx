import { useEffect, useRef, useState, type ReactNode } from 'react';
import ReactMarkdown, { type Components } from 'react-markdown';
import remarkGfm from 'remark-gfm';

interface Props {
  source: string;
}

// Hoisted so every render passes the same references (research R-11). No rehype-raw and no
// dangerouslySetInnerHTML: raw HTML in the answer is escaped and shown as text (FR-019).
const REMARK_PLUGINS = [remarkGfm];

const ALLOWED_PROTOCOLS = ['http:', 'https:', 'mailto:'];

/**
 * Only absolute http, https, and mailto addresses become links (FR-018). This is stricter than
 * react-markdown's default urlTransform. Relative and empty addresses throw in `new URL`.
 */
function isAllowedHref(href?: string): boolean {
  try {
    return ALLOWED_PROTOCOLS.includes(new URL(href ?? '').protocol);
  } catch {
    return false;
  }
}

function SafeLink({ href, children }: { href: string; children: ReactNode }) {
  return (
    <a href={href} target="_blank" rel="noopener noreferrer">
      {children}
    </a>
  );
}

type CopyLabel = 'Copy' | 'Copied' | 'Copy failed';

const COPY_RESET_MS = 2000;

/** A fenced code block with a Copy button that copies only the code text (FR-017, SC-010). */
function CodeBlock({ children }: { children?: ReactNode }) {
  const preRef = useRef<HTMLPreElement>(null);
  const [label, setLabel] = useState<CopyLabel>('Copy');

  // Return to "Copy" after a short while. The cleanup also clears the timer on unmount.
  useEffect(() => {
    if (label === 'Copy') return undefined;
    const timer = setTimeout(() => setLabel('Copy'), COPY_RESET_MS);
    return () => clearTimeout(timer);
  }, [label]);

  const copy = () => {
    // The parser adds one trailing newline to the code; it is not part of the code.
    const text = (preRef.current?.textContent ?? '').replace(/\n$/, '');
    const clipboard = typeof navigator === 'undefined' ? undefined : navigator.clipboard;
    if (!clipboard?.writeText) {
      setLabel('Copy failed');
      return;
    }
    try {
      clipboard.writeText(text).then(
        () => setLabel('Copied'),
        () => setLabel('Copy failed'),
      );
    } catch {
      setLabel('Copy failed');
    }
  };

  return (
    <div className="markdown__code">
      <button type="button" className="markdown__copy" onClick={copy}>
        {label}
      </button>
      <pre ref={preRef}>{children}</pre>
    </div>
  );
}

const COMPONENTS: Components = {
  pre: ({ children }) => <CodeBlock>{children}</CodeBlock>,
  a:({ href, children }) =>
    isAllowedHref(href) ? <SafeLink href={href!}>{children}</SafeLink> : <span>{children}</span>,
  // Images are never loaded (FR-020). An allowed address becomes a link labelled by the alt text.
  img: ({ src, alt }) =>
    typeof src === 'string' && isAllowedHref(src) ? (
      <SafeLink href={src}>{alt || src}</SafeLink>
    ) : (
      <span>{alt}</span>
    ),
  // Wide tables scroll inside the bubble instead of widening the conversation (FR-022).
  table: ({ children }) => (
    <div className="markdown__table-wrap">
      <table>{children}</table>
    </div>
  ),
};

/** Renders an assistant answer as GitHub-style Markdown. Never used for thinking or user text. */
export function MarkdownContent({ source }: Props) {
  return (
    <div className="markdown">
      <ReactMarkdown remarkPlugins={REMARK_PLUGINS} components={COMPONENTS}>
        {source}
      </ReactMarkdown>
    </div>
  );
}
