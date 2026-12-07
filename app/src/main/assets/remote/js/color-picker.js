const clamp = (value, min, max) => Math.min(max, Math.max(min, value));
const validHex = (value) => /^#[0-9a-f]{6}$/i.test(String(value || ''));

function hexToRgb(hex) {
  const value = String(hex || '#000000').replace('#', '');
  return { r: parseInt(value.slice(0, 2), 16) || 0, g: parseInt(value.slice(2, 4), 16) || 0, b: parseInt(value.slice(4, 6), 16) || 0 };
}
function rgbToHex({ r, g, b }) {
  return `#${[r, g, b].map((part) => clamp(Math.round(part), 0, 255).toString(16).padStart(2, '0')).join('')}`.toUpperCase();
}
function rgbToHsv({ r, g, b }) {
  r /= 255; g /= 255; b /= 255;
  const max = Math.max(r, g, b), min = Math.min(r, g, b), d = max - min;
  let h = 0;
  if (d) {
    if (max === r) h = ((g - b) / d) % 6;
    else if (max === g) h = (b - r) / d + 2;
    else h = (r - g) / d + 4;
    h *= 60;
  }
  return { h: (h + 360) % 360, s: max ? d / max * 100 : 0, v: max * 100 };
}
function hsvToRgb({ h, s, v }) {
  s /= 100; v /= 100;
  const c = v * s, x = c * (1 - Math.abs((h / 60) % 2 - 1)), m = v - c;
  const [r, g, b] = h < 60 ? [c, x, 0] : h < 120 ? [x, c, 0] : h < 180 ? [0, c, x]
    : h < 240 ? [0, x, c] : h < 300 ? [x, 0, c] : [c, 0, x];
  return { r: (r + m) * 255, g: (g + m) * 255, b: (b + m) * 255 };
}

/** Small reusable, native-free colour picker for the classic and Bento settings pages. */
export function createColorPicker({ value, label, variant = 'classic', onChange, onApply }) {
  const trigger = document.createElement('button');
  trigger.type = 'button';
  trigger.className = `color-picker-trigger color-picker-trigger--${variant}`;
  const labelText = String(label || '').trim().toLowerCase();
  const triggerLabel = /\bcolou?r\b/.test(labelText)
    ? `Choose ${labelText}`
    : `Choose ${labelText} colour`;
  trigger.setAttribute('aria-label', triggerLabel);
  trigger.title = triggerLabel;
  const paintTrigger = (hex) => {
    trigger.style.setProperty('--picker-swatch', validHex(hex) ? hex : '#000000');
    trigger.innerHTML = '<span aria-hidden="true"></span>';
  };
  let current = validHex(value) ? value.toUpperCase() : '#000000';
  paintTrigger(current);

  trigger.addEventListener('click', () => {
    const rgb = hexToRgb(current);
    const hsv = rgbToHsv(rgb);
    const initial = current;
    let hue = hsv.h, sat = hsv.s, bright = hsv.v;
    const overlay = document.createElement('div');
    overlay.className = `color-picker-layer color-picker-layer--${variant}`;
    const closeGlyph = variant === 'bento'
      ? '<svg viewBox="0 0 24 24" width="26" height="26" fill="none" stroke="currentColor" stroke-width="2.3" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M6 6l12 12M18 6 6 18"/></svg>'
      : '×';
    overlay.innerHTML = `
      <div class="color-picker-dialog" role="dialog" aria-modal="true" aria-label="${label} colour picker">
        <header class="color-picker-head"><div><span class="color-picker-eyebrow">COLOUR PICKER</span><h2>${label}</h2></div><button class="color-picker-close" type="button" aria-label="Close">${closeGlyph}</button></header>
        <div class="color-picker-body">
          <div class="color-picker-preview"><span class="color-picker-preview__swatch"></span><span class="color-picker-preview__value"></span></div>
          <div class="color-picker-fields"><label class="color-picker-hex"><span>HEX</span><input maxlength="7" spellcheck="false" aria-label="Hex colour"></label>
            <div class="color-picker-rgb"><label><span>R</span><input inputmode="numeric" aria-label="Red" maxlength="3"></label><label><span>G</span><input inputmode="numeric" aria-label="Green" maxlength="3"></label><label><span>B</span><input inputmode="numeric" aria-label="Blue" maxlength="3"></label></div>
          </div>
          <div class="color-picker-controls">
            <label class="color-picker-control"><span>HUE</span><input class="color-picker-range color-picker-range--hue" type="range" min="0" max="360" step="1"><output></output></label>
            <label class="color-picker-control"><span>SATURATION</span><input class="color-picker-range color-picker-range--sat" type="range" min="0" max="100" step="1"><output></output></label>
            <label class="color-picker-control"><span>BRIGHTNESS</span><input class="color-picker-range color-picker-range--bright" type="range" min="0" max="100" step="1"><output></output></label>
          </div>
          <footer class="color-picker-actions"><button class="color-picker-cancel" type="button">Cancel</button><button class="color-picker-apply" type="button">Use colour</button></footer>
        </div>
      </div>`;
    const dialog = overlay.firstElementChild;
    const preview = dialog.querySelector('.color-picker-preview__swatch');
    const previewValue = dialog.querySelector('.color-picker-preview__value');
    const hexInput = dialog.querySelector('.color-picker-hex input');
    const rgbInputs = [...dialog.querySelectorAll('.color-picker-rgb input')];
    const ranges = [...dialog.querySelectorAll('.color-picker-range')];
    const outputs = [...dialog.querySelectorAll('.color-picker-control output')];

    const update = (hex) => {
      if (!validHex(hex)) return;
      current = hex.toUpperCase();
      const color = hexToRgb(current);
      const nextHsv = rgbToHsv(color);
      hue = nextHsv.h; sat = nextHsv.s; bright = nextHsv.v;
      ranges[0].value = String(Math.round(hue));
      ranges[1].value = String(Math.round(sat));
      ranges[2].value = String(Math.round(bright));
      outputs.forEach((output, i) => { output.value = `${Math.round([hue, sat, bright][i])}${i ? '%' : '°'}`; output.textContent = output.value; });
      ranges[1].style.setProperty('--range-end', `hsl(${hue} 100% 50%)`);
      ranges[2].style.setProperty('--range-start', `hsl(${hue} ${sat}% 0%)`);
      ranges[2].style.setProperty('--range-end', `hsl(${hue} ${sat}% 100%)`);
      preview.style.backgroundColor = current;
      previewValue.textContent = current;
      if (document.activeElement !== hexInput) hexInput.value = current;
      rgbInputs.forEach((input, i) => { if (document.activeElement !== input) input.value = String([color.r, color.g, color.b][i]); });
      paintTrigger(current);
      onChange?.(current);
    };
    const updateFromHsv = () => update(rgbToHex(hsvToRgb({ h: hue, s: sat, v: bright })));
    ranges.forEach((range, i) => range.addEventListener('input', () => {
      if (i === 0) hue = Number(range.value);
      if (i === 1) sat = Number(range.value);
      if (i === 2) bright = Number(range.value);
      updateFromHsv();
    }));
    hexInput.addEventListener('input', () => {
      const raw = hexInput.value.trim();
      if (validHex(raw)) update(raw);
    });
    rgbInputs.forEach((input, i) => input.addEventListener('input', () => {
      const value = clamp(Number(input.value) || 0, 0, 255);
      const next = hexToRgb(current); ['r', 'g', 'b'][i] && (next[['r', 'g', 'b'][i]] = value);
      update(rgbToHex(next));
    }));

    const close = () => overlay.remove();
    const cancel = () => { current = initial; paintTrigger(initial); onChange?.(initial); close(); };
    overlay.addEventListener('click', (event) => { if (event.target === overlay) cancel(); });
    dialog.querySelector('.color-picker-close').addEventListener('click', cancel);
    dialog.querySelector('.color-picker-cancel').addEventListener('click', cancel);
    dialog.querySelector('.color-picker-apply').addEventListener('click', () => {
      onApply?.(current);
      close();
    });
    dialog.addEventListener('keydown', (event) => { if (event.key === 'Escape') cancel(); });
    document.body.append(overlay);
    update(current);
    dialog.querySelector('.color-picker-close').focus();
  });

  return {
    trigger,
    setValue(next) { if (validHex(next)) { current = next.toUpperCase(); paintTrigger(current); } },
  };
}
