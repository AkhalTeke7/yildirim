import assert from 'node:assert/strict';
import { readableStream } from '../../app/src/main/assets/remote/js/stream-content.js';
for (const raw of ['```tool\n{"tool":"create_test_indicator","args":{"code":"abc', '```tool {"tool":"run","args":{', '{"tool":"run","args":{', '```json\n{"tool":"run","args":{']) {
 for (let i=1;i<=raw.length;i++) {
  const visible=readableStream(raw.slice(0,i));
  assert.equal(visible,'',`protocol prefix ${JSON.stringify(raw.slice(0,i))} stays hidden`);
 }
}
assert.equal(readableStream('call:create_test_indicator {"name":"EMA","code":"...'), '');
assert.equal(readableStream('call:create*test*indicator {"name":"EMA"}'), '');
assert.equal(readableStream('Hello\n```tool\n{"tool":"run"}\n```\n**Done**'),'Hello\n\n**Done**');
assert.equal(readableStream('## Heading\nA **clear** answer'),'## Heading\nA **clear** answer');
assert(readableStream('```pine\n//@version=5\nindicator("EMA")').includes('indicator("EMA")'),'ordinary unfinished code is still visible');
assert.equal(readableStream('<img src=x onerror=alert(1)>'),'<img src=x onerror=alert(1)>','sanitization remains the safe markdown renderer’s responsibility');
console.log('OK — tool protocol hidden at every token boundary; prose and ordinary code preserved');
