import assert from 'node:assert/strict';

const values = new Map();
const replacements = [];
globalThis.localStorage = {
  getItem: key => values.get(key) ?? null,
  setItem: (key, value) => values.set(key, String(value)),
};
globalThis.document = { cookie: '' };
globalThis.location = {
  hash: '#/markets',
  replace: value => replacements.push(value),
};

const { getUiStyle, setUiStyle, followSavedStyle } = await import('../../app/src/main/assets/remote/js/ui-style.js');

assert.equal(getUiStyle(), 'bento', 'a new browser with no saved choice starts in Bento');
assert.equal(followSavedStyle(), true, 'the Classic entry follows the first-visit Bento default');
assert.equal(replacements.at(-1), '/bento.html#/markets', 'first entry keeps the destination while opening Bento');

setUiStyle('classic');
assert.equal(getUiStyle(), 'classic', 'an explicit Classic choice is preserved');
assert.match(document.cookie, /yildirim_ui_style=classic/);
assert.equal(followSavedStyle(), false, 'an explicit Classic choice does not redirect');

setUiStyle('bento');
assert.equal(getUiStyle(), 'bento', 'an explicit Bento choice is preserved');
assert.match(document.cookie, /yildirim_ui_style=bento/);

document.cookie = '';
values.set('yildirim.ui.style', 'invalid');
assert.equal(getUiStyle(), 'bento', 'an unknown value falls back to Bento');
globalThis.localStorage = {
  getItem() { throw new Error('storage blocked'); },
  setItem() { throw new Error('storage blocked'); },
};
document.cookie = '';
assert.equal(getUiStyle(), 'bento', 'blocked storage still uses the Bento first-visit default');
setUiStyle('classic');
assert.equal(getUiStyle(), 'classic', 'the cookie preserves an explicit choice when storage is blocked');
setUiStyle('bento');
assert.equal(getUiStyle(), 'bento', 'the cookie also preserves an explicit Bento choice');
document.cookie = '';
assert.equal(getUiStyle(), 'bento', 'no saved choice still means Bento');
console.log('OK — first visit defaults to Bento; explicit Classic/Bento choices persist');
