import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import type { ThinkingStatus } from '../types/chat';

interface Props {
  text: string;
  status: ThinkingStatus;
  startedAt?: number;
  endedAt?: number;
}

/**
 * The model's reasoning for one reply, shown apart from the answer (spec FR-007 to FR-014,
 * research R-12). It is expanded while thinking streams and collapses by itself when thinking
 * ends, unless the customer has toggled it. The text is always plain text, never Markdown or HTML.
 * The subtree is `aria-live="off"` so screen readers do not announce every reasoning chunk.
 *
 * While streaming, the text region follows the newest text until the customer scrolls up
 * (FR-014). Scrolling back to the bottom resumes following.
 */
export function ThinkingBubble({ text, status, startedAt, endedAt }: Props) {
  const regionId = useId();
  const [expanded, setExpanded] = useState(status === 'streaming');
  const userToggled = useRef(false);
  const regionRef = useRef<HTMLDivElement>(null);
  // True while the region is scrolled to (or within a few pixels of) the bottom.
  const pinned = useRef(true);

  useEffect(() => {
    if (status !== 'streaming' && !userToggled.current) {
      setExpanded(false);
    }
  }, [status]);

  useLayoutEffect(() => {
    const el = regionRef.current;
    if (el && status === 'streaming' && expanded && pinned.current) {
      el.scrollTop = el.scrollHeight;
    }
    // Follow new text only; status and expanded are read as they are at that moment.
  }, [text]);

  const onScroll = useCallback(() => {
    const el = regionRef.current;
    if (el) {
      pinned.current = el.scrollHeight - el.scrollTop - el.clientHeight <= 8;
    }
  }, []);

  const toggle = useCallback(() => {
    userToggled.current = true;
    setExpanded((open) => !open);
  }, []);

  return (
    <section className="thinking" data-status={status} aria-live="off">
      <button
        type="button"
        className="thinking__toggle"
        aria-expanded={expanded}
        aria-controls={regionId}
        onClick={toggle}
      >
        {label(status, startedAt, endedAt)}
      </button>
      <div
        id={regionId}
        ref={regionRef}
        className="thinking__text"
        hidden={!expanded}
        onScroll={onScroll}
      >
        {text}
      </div>
    </section>
  );
}

function label(status: ThinkingStatus, startedAt?: number, endedAt?: number): string {
  if (status === 'streaming') {
    return 'Thinking…';
  }
  if (status === 'stopped') {
    return 'Stopped';
  }
  const n = Math.max(1, Math.round(((endedAt ?? 0) - (startedAt ?? 0)) / 1000));
  return `Thought for ${n} second${n === 1 ? '' : 's'}`;
}
