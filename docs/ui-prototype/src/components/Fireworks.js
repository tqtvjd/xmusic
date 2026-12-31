import { drawSpringShell } from './SpringFireworks.js';

// 单朵烟花共用归一化时间轴，粒子轨迹在一次绽放中保持稳定。
export function drawFirework(ctx, x, y, radius, age, seed, palette) {
  if (age < 0 || age >= 1) return;
  ctx.save();
  ctx.translate(x, y);
  ctx.lineCap = 'round';
  if (age < .3) {
    const u = age / .3;
    const h = radius * 1.6 * (1 - u) ** 2;
    ctx.strokeStyle = palette?.[0] ?? '#ffd479';
    for (let j = 0; j < 10; j++) {
      ctx.globalAlpha = (1 - j / 10) * u;
      ctx.beginPath();
      ctx.moveTo(0, h + j * 2);
      ctx.lineTo(0, h + j * 2 + 1.6);
      ctx.stroke();
    }
  } else {
    const u = (age - .3) / .7;
    const spread = 1 - (1 - u) ** 3;
    for (let i = 0; i < 46; i++) {
      const a = i * 2.4 + seed;
      const r = radius * (.74 + .24 * Math.sin(i * 73 + seed));
      const dx = Math.cos(a) * r, dy = Math.sin(a) * r;
      const fall = radius * .32 * u * u;
      const tail = Math.max(0, spread - .28 * (1 - u));
      ctx.strokeStyle = palette?.[i % palette.length] ?? ['#fff5bb','#ffb04c','#ff7551'][i % 3];
      ctx.globalAlpha = (1 - u ** 1.4) * (.8 + .2 * Math.cos(i + u * 22));
      ctx.lineWidth = 1.65 - u;
      ctx.beginPath();
      ctx.moveTo(dx * tail, dy * tail + fall);
      ctx.lineTo(dx * spread, dy * spread + fall);
      ctx.stroke();
    }
  }
  ctx.restore();
}

// 收藏反馈只在按钮附近绘制，重复点击时结束上一轮。
export function celebrate(button) {
  if (!button || matchMedia('(prefers-reduced-motion: reduce)').matches) return;
  button.querySelector('.favorite-sparks')?.remove();
  const canvas = document.createElement('canvas');
  canvas.className = 'favorite-sparks';
  canvas.setAttribute('aria-hidden','true');
  canvas.width = canvas.height = 184;
  button.append(canvas);
  const ctx = canvas.getContext('2d');
  ctx.scale(2, 2);
  const start = performance.now();
  function frame(now) {
    const t = (now - start) / 680;
    if (t >= 1 || !button.isConnected || !button.closest('.full-player.active') ||
        button.getAttribute('aria-pressed') !== 'true') return canvas.remove();
    ctx.clearRect(0,0,92,92);
    drawSpringShell(ctx,46,46,39,.19 + .81 * t,3);
    requestAnimationFrame(frame);
  }
  requestAnimationFrame(frame);
}
