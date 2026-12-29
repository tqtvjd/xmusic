import test from 'node:test';
import assert from 'node:assert/strict';
import { sampleCover, derivePalette } from '../src/pages/player/palette.js';

const sample = (...colors) => sampleCover(new Uint8ClampedArray(colors.flatMap(rgb => [...rgb, 255])));
const spring = {
  mode: 'blended', baseColor: '#850F1C', accentColor: '#FFD889',
  themeWeight: { mini: .8, fullscreen: .6 },
};
const blue = [0, 0, 255], red = [255, 0, 0], white = [255, 255, 255];

function luminance(hex) {
  const [r, g, b] = hex.slice(1).match(/../g).map(c => parseInt(c, 16) / 255)
    .map(v => v <= .04045 ? v / 12.92 : ((v + .055) / 1.055) ** 2.4);
  return .2126 * r + .7152 * g + .0722 * b;
}

test('空图与透明图使用同一套石墨灰回退色，纯黑与纯白仍保留层次', () => {
  assert.equal(sampleCover([]), null);
  assert.equal(sampleCover([...red, 0]), null);
  assert.deepEqual(derivePalette(null), derivePalette(undefined, { mode: 'adaptive' }));
  const dark = derivePalette(sample([0, 0, 0]));
  const light = derivePalette(sample(white));
  assert.ok(luminance(dark.top) < luminance(light.top));
  assert.ok(luminance(light.mini) > luminance(light.miniEnd));
});

test('色彩相邻的夜空在浅色烟花之间仍保留蓝色', () => {
  const sky = sample([33, 58, 94], [34, 46, 88], [253, 202, 150], [255, 212, 160]);
  assert.ok(sky.main.h > 200 && sky.main.h < 245);
  assert.ok(sky.secondary.h < 50);
});

test('淡化白边，保留主色与不同色相的辅助色', () => {
  const primary = derivePalette(sample(blue));
  const duo = derivePalette(sample(white, white, white, blue, blue, red));
  assert.equal(duo.top, primary.top);
  assert.equal(duo.glow, derivePalette(sample(red)).glow);
});

test('自适应主题可以单独指定强调色和无封面回退色', () => {
  const adaptive = { mode: 'adaptive', baseColor: '#850F1C', accentColor: '#FFD889' };
  const cover = sample(blue);
  const colored = derivePalette(cover, adaptive);
  assert.equal(colored.mini, derivePalette(cover).mini);
  assert.equal(colored.accent, '#ffd889');
  assert.deepEqual(derivePalette(null, adaptive), derivePalette(null, spring));
});

test('春节融合保留红色和金色，固定策略完全忽略封面', () => {
  const cold = derivePalette(sample(blue), spring);
  const warm = derivePalette(sample(red), spring);
  assert.notEqual(cold.top, warm.top);
  assert.equal(cold.accent, '#ffd889');
  for (const color of [cold.mini, cold.top, warm.mini, warm.top]) {
    const [r, g, b] = color.slice(1).match(/../g).map(c => parseInt(c, 16));
    assert.ok(r > Math.max(g, b) * 1.5);
  }
  const fixed = { ...spring, mode: 'fixed' };
  assert.deepEqual(derivePalette(null, fixed), derivePalette(sample(blue), fixed));
  assert.deepEqual(derivePalette(null, spring), derivePalette(null, fixed));
});

test('覆盖 RGB 色域和过暗强调色，保证播放器背景与强调色对比度', () => {
  for (let r = 0; r <= 255; r += 51) {
    for (let g = 0; g <= 255; g += 51) {
      for (let b = 0; b <= 255; b += 51) {
        const cover = sample([r, g, b]);
        for (const policy of [undefined, spring, { ...spring, accentColor: '#111111' }]) {
          const palette = derivePalette(cover, policy);
          for (const hex of Object.values(palette)) assert.match(hex, /^#[0-9a-f]{6}$/);
          for (const bg of [palette.mini, palette.miniEnd, palette.top, palette.bottom]) {
            assert.ok(luminance(bg) < .082);
            assert.ok((luminance(palette.accent) + .05) / (luminance(bg) + .05) >= 5.5);
          }
        }
      }
    }
  }
});
