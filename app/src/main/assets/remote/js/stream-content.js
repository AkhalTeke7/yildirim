/** Presentation only: never expose partial tool-protocol payloads in the answer.
 * Keep the original stream untouched for execution and preserve ordinary code fences.
 */
export function readableStream(text) {
  return String(text || '').trimEnd()
    .replace(/(^|\n)[ \t]*(?:```[ \t]*)?call:[\s\S]*$/gi, '$1')
    .replace(/```tool\b[\s\S]*?(?:```|$)/gi, '')
    .replace(/(^|\n)[ \t]*```(?:json)?[ \t]*\n?[ \t]*\{[ \t]*"tool"[\s\S]*?(?:```|$)/gi, '$1')
    .replace(/(^|\n)[ \t]*\{[ \t]*"tool"[\s\S]*$/g, '$1')
    // A fence language or protocol header can itself arrive one character at a time.
    .replace(/(^|\n)[ \t]*`{1,3}[^`\n]*$/g, '$1')
    .replace(/```(?:json)?\s*(?:\{\s*"?(?:t(?:o(?:o(?:l)?)?)?)?)?$/gi, '')
    .replace(/(^|\n)[ \t]*\{[ \t]*"?(?:t(?:o(?:o(?:l)?)?)?)?$/g, '$1')
    .trim();
}
