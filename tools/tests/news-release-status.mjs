import assert from 'node:assert/strict';
import { isReleased } from '../../app/src/main/assets/remote/js/news-status.js';
for (const actual of ['', ' ', '-', '—', 'N/A', 'null', null, undefined]) {
  assert.equal(isReleased({time: 100, actual}, 200), false);
}
for (const actual of [0, '0', '2.5%', '-0.2', 'Revised']) {
  assert.equal(isReleased({time: 100, actual}, 200), true);
  assert.equal(isReleased({time: 300, actual}, 200), false);
}
assert.equal(isReleased({time: 'invalid', actual: 2}, 200), false);
console.log('OK — Released requires a published actual and a passed timestamp; zero counts, placeholders do not');
