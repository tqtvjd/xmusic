import { test } from 'node:test';
import assert from 'node:assert/strict';
import { drawSpringShell, drawSpringSky } from '../src/components/SpringFireworks.js';

function recorder() {
  const calls = [], saved = [];
  const ctx = {
    globalAlpha: .6,
    globalCompositeOperation: 'source-over',
    save() { saved.push([this.globalAlpha, this.globalCompositeOperation]); },
    restore() { [this.globalAlpha, this.globalCompositeOperation] = saved.pop(); },
    createRadialGradient() { return { addColorStop() {} }; },
    beginPath() {}, fill() {}, stroke() {}, fillRect() {},
  };
  for (const name of ['translate', 'moveTo', 'lineTo', 'arc']) {
    ctx[name] = (...args) => {
      assert.ok(args.every(Number.isFinite));
      assert.ok(ctx.globalAlpha >= 0 && ctx.globalAlpha <= .6);
      calls.push([name, ...args]);
    };
  }
  return { ctx, calls, saved };
}

test('四种花型各自稳定，重绘同一时刻不会随机跳动', () => {
  function render(index) {
    const { ctx, calls, saved } = recorder();
    drawSpringShell(ctx, 60, 50, 38, .52, index);
    assert.equal(saved.length, 0);
    assert.equal(ctx.globalAlpha, .6);
    assert.equal(ctx.globalCompositeOperation, 'source-over');
    return calls;
  }
  const shapes = [0, 1, 2, 3].map(render);
  assert.deepEqual(shapes, [0, 1, 2, 3].map(render));
  assert.equal(new Set(shapes.map(calls => calls.filter(([op]) => op === 'arc').length)).size, 4);
});

test('升空、绽放和熄灭的边界不会残留图层状态', () => {
  const { ctx, calls, saved } = recorder();
  for (const age of [-.1, 1, 1.2]) drawSpringShell(ctx, 80, 35, 35, age, 0);
  assert.equal(calls.length, 0);
  for (const age of [0, .18, .19, .2, .8, .999]) drawSpringShell(ctx, 80, 35, 35, age, 0);
  assert.equal(saved.length, 0);
  assert.equal(ctx.globalAlpha, .6);
});

test('春节页头一次最多两朵，主花之间有停顿', () => {
  const counts = new Set();
  for (let t = 0; t < 14; t += .1) {
    const { ctx, calls } = recorder();
    drawSpringSky(ctx, 320, 148, t);
    counts.add(calls.filter(([op]) => op === 'translate').length);
  }
  assert.deepEqual(counts, new Set([0, 1, 2]));
});
