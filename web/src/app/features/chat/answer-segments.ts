/** A piece of an answer: plain text or a citation marker like {@code [2]}. */
export type Segment = { text: string } | { cite: number };

/**
 * Splits an answer on {@code [n]} markers so the template can render them as links to the
 * sources, without innerHTML (the answer is model output and is never trusted as markup).
 */
export function segments(answer: string): Segment[] {
  const out: Segment[] = [];
  const re = /\[(\d{1,2})]/g;
  let last = 0;
  for (let m = re.exec(answer); m; m = re.exec(answer)) {
    if (m.index > last) {
      out.push({ text: answer.slice(last, m.index) });
    }
    out.push({ cite: Number(m[1]) });
    last = m.index + m[0].length;
  }
  if (last < answer.length) {
    out.push({ text: answer.slice(last) });
  }
  return out;
}
