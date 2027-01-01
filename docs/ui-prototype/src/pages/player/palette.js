// 只处理像素和色板，不依赖 DOM。色相用角度，饱和度与明度均为 0～1。
const clamp = (x, min, max) => Math.max(min, Math.min(max, x));
const arc = (a, b) => (b - a + 540) % 360 - 180;

function hsl(r, g, b) {
  const max = Math.max(r, g, b), min = Math.min(r, g, b);
  const d = max - min;
  const l = (max + min) / 510;
  if (!d) return { h: 0, s: 0, l };
  const sector = max === r ? (g - b) / d : max === g ? (b - r) / d + 2 : (r - g) / d + 4;
  return { h: (sector * 60 + 360) % 360, s: d / (255 - Math.abs(max + min - 255)), l };
}

function parseColor(hex) {
  return /^#[\da-f]{6}$/i.test(hex) ? hsl(...hex.slice(1).match(/../g).map(x => parseInt(x, 16))) : null;
}

// 色相分桶，避免互补色直接求平均。降低空白边框、暗角和半透明像素的权重。
export function sampleCover(rgba) {
  const bins = new Map();
  for (let i = 0; i + 3 < (rgba?.length ?? 0); i += 4) {
    const alpha = rgba[i + 3] / 255;
    if (alpha < .1) continue;
    const r = rgba[i], g = rgba[i + 1], b = rgba[i + 2];
    const chroma = (Math.max(r, g, b) - Math.min(r, g, b)) / 255;
    const { h, l } = hsl(r, g, b);
    const key = chroma < .055 ? -1 : Math.round(h / 30) % 12;
    const weight = alpha * (.08 + Math.sqrt(chroma)) * (.2 + .8 * clamp((.8 - l) / .45, 0, 1));
    if (!bins.has(key)) bins.set(key, { weight: 0, r: 0, g: 0, b: 0 });
    const bin = bins.get(key);
    bin.weight += weight;
    bin.r += weight * r;
    bin.g += weight * g;
    bin.b += weight * b;
  }
  if (!bins.size) return null;
  // 将相邻色桶的支持计入主色，偏向适合深色背景的中暗色群，弱化分散的高光。
  const colors = [...bins.values()]
    .map(({ r, g, b, weight }) => ({ ...hsl(r / weight, g / weight, b / weight), weight }));
  for (const c of colors) {
    const support = colors.reduce((sum, other) =>
      sum + (c !== other && Math.abs(arc(c.h, other.h)) < 46 ? other.weight * .55 : 0), 0);
    c.score = (c.weight + Math.min(c.weight * .5, support)) * clamp(1 - c.l, .18, .72) ** 2;
  }
  colors.sort((a, b) => b.score - a.score);
  const main = colors[0];
  const secondary = colors.find(c => c.weight > main.weight * .16 && c.s > .15 && Math.abs(arc(main.h, c.h)) > 34);
  return { main, secondary: secondary ?? main };
}

// 绿色、黄色在相同 HSL 明度下比蓝色亮得多，按实际相对亮度限制背景与强调色。
function tone({ h, s }, l, min = 0, max = 1) {
  const channel = n => {
    const k = (n + h / 30 + 12) % 12;
    return l - s * Math.min(l, 1 - l) * clamp(Math.min(k - 3, 9 - k), -1, 1);
  };
  const rgb = [0, 8, 4].map(channel);
  const [r, g, b] = rgb.map(x => x <= .04045 ? x / 12.92 : ((x + .055) / 1.055) ** 2.4);
  const y = .2126 * r + .7152 * g + .0722 * b;
  const target = clamp(y, min, max);
  if (target !== y) {
    const end = y < min ? 1 : 0;
    const ratio = (target - y) / (end - y);
    const linear = [r, g, b];
    for (let i = 0; i < 3; i++) {
      const x = linear[i] + (end - linear[i]) * ratio;
      rgb[i] = x <= .0031308 ? 12.92 * x : 1.055 * x ** (1 / 2.4) - .055;
    }
  }
  return '#' + rgb.map(x => Math.round(x * 255).toString(16).padStart(2, '0')).join('');
}

// 桌面歌词按白色未唱字限制所有封面的高亮亮度，近灰色使用稳定的蓝色。
export function desktopLyricAccent(sample) {
  if (!sample) return null;
  const { h, s, l } = sample.main;
  const chroma = s * (1 - Math.abs(2 * l - 1));
  return tone({ h: chroma < .055 ? 210 : h, s: .85 }, .56, .22, .29);
}

function adaptive(color) {
  if (!color) return { h: 226, s: .11, l: .5 };
  const chroma = color.s * (1 - Math.abs(2 * color.l - 1));
  if (chroma < .055) return { h: 226, s: .07, l: color.l };
  return { ...color, s: clamp(.18 + .66 * color.s, .31, .68) };
}

export function derivePalette(sample, policy = {}) {
  const base = !sample || policy.mode === 'blended' || policy.mode === 'fixed' ? parseColor(policy.baseColor) : null;
  // 以主题色为锚，在最短色相弧上有限偏移，避免互补色把主题冲成灰色。
  function blend(color, weight) {
    const source = adaptive(color);
    if (!base) return source;
    if (!color || policy.mode === 'fixed') return base;
    if (weight === 0) return source;
    const share = 1 - clamp(weight, 0, 1);
    return {
      h: base.h + (source.s < .1 ? 0 : clamp(arc(base.h, source.h), -54, 54) * share),
      s: base.s + (source.s - base.s) * share,
      l: base.l + (source.l - base.l) * share,
    };
  }
  const mini = blend(sample?.main, policy.themeWeight?.mini ?? .8);
  const full = blend(sample?.main, policy.themeWeight?.fullscreen ?? .6);
  const glow = blend(sample?.secondary, policy.themeWeight?.fullscreen ?? .6);
  const accent = parseColor(policy.accentColor) ?? { ...mini, s: Math.min(1, mini.s * 1.45), l: .8 };
  return {
    mini: tone(mini, .23 + mini.l * .105, 0, .068),
    miniEnd: tone(mini, .16 + mini.l * .08, 0, .036),
    top: tone(full, .26 + full.l * .11, 0, .08),
    bottom: tone({ ...full, s: full.s * .78 }, .07 + full.l * .046, 0, .018),
    glow: tone(glow, .47, 0, .28),
    accent: tone(accent, accent.l, .69),
  };
}
