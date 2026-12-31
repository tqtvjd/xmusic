// 用固定种子生成每朵烟花，画帧时只求轨迹，不重新抽样。
const TAU = 2 * Math.PI;
const gold = '#FFD174', ivory = '#FFF6CB', peach = '#FF977B';
const rose = '#FF82B3', jade = '#72F3DE', blue = '#84CFFF';
const clamp = x => Math.max(0, Math.min(1, x));
const travel = t => 1 - Math.exp(-4.6 * t);

function makeShell(kind, seed) {
  const stars = [];
  const random = () => {
    seed = (Math.imul(1664525, seed) + 1013904223) >>> 0;
    return seed / 4294967296;
  };
  const rotation = random() * TAU;
  // 各圈独立设置速度、重力、曳光长度与点火延迟。珠环保持规整，柳枝更松散。
  function ring(count, speed, colors, gravity, trail, delay = 0, bead = false) {
    for (let i = 0; i < count; i++) {
      const angle = rotation + delay * 7 + (i + (random() - .5) * (bead ? .07 : .36)) * TAU / count;
      const v = speed * (1 - random() * (bead ? .025 : .16));
      stars.push({
        vx: Math.cos(angle) * v, vy: Math.sin(angle) * v,
        gravity: gravity * (.88 + random() * .24),
        color: colors[i % colors.length], bead,
        trail: trail * (.84 + random() * .32),
        start: delay + random() * .023, life: .72 + random() * .25 - delay,
        phase: random() * TAU,
      });
    }
  }
  switch (kind) {
    case 0: // 金柳：长光迹向下弯曲，末端分裂成余烬。
      ring(27, 1, [gold, ivory, peach], 1.12, .52);
      ring(14, .64, [rose, gold], .82, .37, .04);
      break;
    case 1: // 珠环：两道点状外圈包住稍晚开放的花心。
      ring(30, 1, [peach, gold], .09, .05, 0, true);
      ring(24, .79, [ivory], .09, .05, .035, true);
      ring(14, .56, [jade, ivory], .14, .38, .09);
      break;
    case 2: // 牡丹：冷色内层和桃金外层错开绽放。
      ring(31, 1, [rose, peach, ivory], .38, .27);
      ring(21, .68, [blue, jade], .28, .25, .06);
      ring(10, .36, [gold], .22, .19, .11);
      break;
    case 3: // 菊花：细长放射线与短穗交替。
      ring(19, 1, [ivory, gold], .21, .49);
      ring(19, .75, [gold, peach], .26, .26, .024);
      ring(12, .42, [ivory], .24, .1, .09, true);
      break;
  }
  return stars;
}

const shells = [];

function dot(ctx, x, y, radius) {
  ctx.beginPath();
  ctx.arc(x, y, radius, 0, TAU);
  ctx.fill();
}

function launch(ctx, radius, u, drift, opacity) {
  // 升空时先快后慢，尾焰由前几个时刻的位置采样。
  for (let i = 0; i < 16; i++) {
    const t = u - i * .022;
    if (t < 0) break;
    const x = drift * (1 - t) + .7 * Math.sin(t * 9) * (1 - t);
    const y = radius * 1.62 * (1 - t) ** 1.65;
    ctx.globalAlpha = opacity * clamp(6 * t) * (1 - i / 16) ** 2;
    ctx.fillStyle = i < 3 ? ivory : gold;
    dot(ctx, x, y, i === 0 ? 1.35 : .85);
  }
}

// 进度 0~.19 为升空，之后的粒子位移由空气阻力和重力共同决定。
export function drawSpringShell(ctx, x, y, radius, age, index) {
  if (age < 0 || age >= 1 || radius <= 0) return;
  const opacity = ctx.globalAlpha;
  ctx.save();
  ctx.translate(x, y);
  ctx.lineCap = 'round';
  ctx.globalCompositeOperation = 'screen';
  if (age < .19) {
    launch(ctx, radius, age / .19, index % 2 ? -6 : 7, opacity);
    ctx.restore();
    return;
  }
  const u = (age - .19) / .81;
  const flash = Math.exp(-u * 17);
  const halo = ctx.createRadialGradient(0, 0, 0, 0, 0, radius * .72);
  halo.addColorStop(0, '#FFF0A4');
  halo.addColorStop(.34, '#FFAE48');
  halo.addColorStop(1, '#FF812000');
  ctx.globalAlpha = opacity * flash * .68;
  ctx.fillStyle = halo;
  ctx.fillRect(-radius, -radius, radius * 2, radius * 2);
  ctx.fillStyle = ivory;
  dot(ctx, 0, 0, 2.6 * flash);
  const scale = Math.min(1.35, radius / 44);
  // 柔光仅用于爆心，花瓣用自身色彩，避免叠在朱红底上全部泛白。
  ctx.globalCompositeOperation = 'source-over';
  ctx.lineCap = 'butt';
  const id = index % 12;
  const stars = shells[id] ??= makeShell(id % 4, 107 + 7919 * id);
  for (const star of stars) {
    const t = u - star.start;
    if (t <= 0 || t >= star.life) continue;
    const f = t / star.life;
    const fade = clamp((1 - f) * 2.55) * clamp(t * 20);
    const light = fade * (1 - .24 * f * (1 + Math.cos(star.phase + 39 * t)));
    const dx = radius * star.vx, dy = radius * star.vy, g = radius * star.gravity;
    const distance = travel(t);
    const headX = dx * distance, headY = dy * distance + g * t * t;
    ctx.strokeStyle = ctx.fillStyle = star.color;
    // 分段回溯同一条抛物线，越靠尾部越细、越暗，避免整条直线平移。
    const steps = star.bead ? 1 : 5;
    const span = Math.min(t, star.trail * (.65 + .35 * f));
    let px = headX, py = headY;
    for (let j = 1; j <= steps; j++) {
      const q = t - span * j / steps;
      const d = travel(q);
      const nx = dx * d, ny = dy * d + g * q * q;
      const strength = 1 - (j - 1) / steps;
      ctx.lineWidth = scale * (.34 + strength * (1.34 - .59 * f));
      ctx.globalAlpha = opacity * light * strength * (star.bead ? .32 : .96);
      ctx.beginPath();
      ctx.moveTo(px, py);
      ctx.lineTo(nx, ny);
      ctx.stroke();
      px = nx;
      py = ny;
    }
    ctx.globalAlpha = opacity * light;
    dot(ctx, headX, headY, scale * (star.bead ? 1.32 : 1.04) * (1 - .38 * f));
    if (star.gravity > .7 && f > .33) {
      ctx.globalAlpha *= .55;
      dot(ctx, headX + Math.sin(star.phase) * 1.4, headY + 3 * f, scale * .7);
    }
  }
  ctx.restore();
}

// 两侧交错发射，主花之间偶尔补一朵小花，避开中央生肖、左侧标题和右侧平台入口。
const sequence = [
  // 起始秒、横坐标、纵坐标、半径、持续秒、花型
  [0, 290, 43, 42, 2.7, 0], [1.3, 101, 42, 34, 2.1, 1],
  [3.6, 361, 44, 33, 2.2, 2], [4.05, 293, 54, 25, 1.82, 3],
  [6.35, 123, 40, 39, 2.6, 4], [8.2, 324, 45, 39, 2.38, 5],
  [10.6, 105, 43, 40, 2.4, 6], [11.38, 315, 48, 39, 2.55, 7],
];

export function drawSpringSky(ctx, w, h, seconds) {
  const scale = Math.min(w / 412, h / 154);
  for (const [start, x, y, radius, duration, index] of sequence) {
    const age = ((seconds + .22 - start + 14) % 14) / duration;
    if (age < 1) drawSpringShell(ctx, w * x / 412, y * scale, radius * scale, age, index);
  }
}

