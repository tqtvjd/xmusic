import './panel-transfer.css';

const phone = document.getElementById('phone');
const find = selector => phone.querySelector(selector);
const bar = find('#full-player .slider-bar');
const progress = find('#fp-progress-fill');
const thumb = progress.querySelector('.slider-thumb');
const seek = find('#dock-seek');
const transport = [...phone.querySelectorAll('.transport-row button')];
const mix = (a, b, t) => a + (b - a) * t;
function smooth(start, end, value) {
  const t = Math.min(1, Math.max(0, (value - start) / (end - start)));
  return t * t * (3 - 2 * t);
}

// 共享图层只绘制，不接管焦点或修改播放状态。布局中的按钮始终留在原位供测量。
const layer = document.createElement('div');
layer.className = 'transfer-layer';
layer.hidden = true;
layer.inert = true;
find('#player-art').prepend(layer);
const line = document.createElement('div');
line.className = 'transfer-line';
const fill = document.createElement('div');
const dot = document.createElement('i');
line.append(fill, dot);
layer.append(line);
const parts = [];
function add(source, target, icon = true) {
  const node = icon ? target.querySelector('svg').cloneNode(true) : document.createElement('span');
  layer.append(node);
  const item = { source, target, node, icon };
  parts.push(item);
  return item;
}
const heart = add(find('#dock-favorite'), find('#fp-fav-btn'));
const lyricHeart = find('#fp-lyrics-fav-btn');
add(find('#dock-prev'), transport[1]);
const next = add(find('#dock-next'), transport[3]);
const queue = add(find('#dock-queue'), transport[4]);
add(find('#dock-elapsed'), find('#fp-time-current'), false);
const duration = add(find('#dock-duration'), find('#fp-time-total'), false);

let geometry;
export function measureTransfer() {
  const origin = phone.getBoundingClientRect();
  function box(el) {
    const r = el.getBoundingClientRect();
    return { x:r.x - origin.x + r.width / 2, y:r.y - origin.y + r.height / 2, w:r.width };
  }
  const expanded = phone.classList.contains('dock-expanded');
  geometry = {
    mini:box(find('.mini-ring-btn')), play:box(transport[2]), bar:box(bar),
    seek:box(seek), expanded, lyric:box(lyricHeart)
  };
  if (expanded) {
    for (const part of parts) {
      const { source, target, icon } = part;
      part.start = box(source);
      part.end = box(target);
      if (!icon) continue;
      part.small = box(source.querySelector('svg')).w;
      part.large = box(target.querySelector('svg')).w;
    }
  }
  // 直接读取两端已解析的主题材质，渐变、纯色及新皮肤共用同一条轨迹。
  fill.style.background = getComputedStyle(progress).background;
  dot.style.background = getComputedStyle(thumb).background;
  dot.style.boxShadow = getComputedStyle(thumb).boxShadow;
  line.style.background = getComputedStyle(bar).background;
  layer.style.setProperty('--transfer-favorite', getComputedStyle(heart.target).color);
}

function drawPanel(t, lyrics, record) {
  const pressed = heart.source.getAttribute('aria-pressed') === 'true';
  heart.node.style.fill = pressed ? 'currentColor' : 'none';
  heart.node.style.color = pressed
    ? 'color-mix(in srgb,var(--transfer-favorite) var(--transfer-weight),var(--mini-accent))'
    : 'inherit';
  const lineY = mix(geometry.seek.y, geometry.bar.y, t);
  const timeY = mix(duration.start.y, duration.end.y, t);
  const playX = mix(geometry.mini.x, geometry.play.x, t);
  const playY = mix(geometry.mini.y, geometry.play.y, t);
  for (const part of parts) {
    const { start, end, node, icon } = part;
    let x = mix(start.x, end.x, t);
    let y = mix(start.y, end.y, t);
    let alpha = 1;
    if (part === heart) {
      // 先让唱片从右侧升起，收藏再沿弧线跟上歌名。歌词页直接对齐顶栏收藏。
      x += (geometry.lyric.x - end.x) * lyrics;
      y += (geometry.lyric.y - end.y) * lyrics + 88 * (t - lyrics) * (1 - t);
    } else if (icon) {
      // 先让进度条通过，再从下方接续。队列需额外让出总时长的位置。
      const travel = .25 * t + .75 * smooth(.2, .63, t);
      y = mix(start.y, end.y, travel);
      if (part === next) x += 80 * t * (1 - t);
      alpha = smooth(9, 24, Math.abs(y - lineY));
      if (part === queue) alpha *= smooth(12, 25, Math.abs(y - timeY));
      const radius = mix(16, 32, t);
      alpha *= smooth(radius + 7, radius + 18, Math.hypot(x - playX, y - playY));
    }
    if (icon) {
      if (record) {
        const gap = Math.hypot(x - record.x, y - record.y) - record.r;
        alpha *= smooth(6, 20, gap);
      }
      node.style.opacity = alpha;
      const size = mix(part.small, part.large, t);
      node.style.width = node.style.height = size + 'px';
    } else {
      // 时长位可能处于「剩余时长」模式，但半展开面板与飞行文本必须恒为总时长，取 data-total-label 镜像值。
      const text = part === duration && part.target.dataset.totalLabel
        ? part.target.dataset.totalLabel
        : part.target.textContent;
      if (node.textContent !== text) node.textContent = text;
    }
    node.style.transform = `translate3d(${x}px,${y}px,0) translate(-50%,-50%)`;
  }
}

export function drawTransfer(mode, expansion, active, lyrics = 0, record) {
  if (!active) {
    if (!layer.hidden) {
      phone.classList.remove('panel-transfer','progress-transfer');
      layer.hidden = true;
    }
    return;
  }
  if (!geometry) measureTransfer();
  const { mini, play, bar:goal, seek:start } = geometry;
  const expanded = mode === 'expanded' && geometry.expanded;
  if (layer.hidden) {
    layer.hidden = false;
    phone.classList.add('progress-transfer');
    phone.classList.toggle('panel-transfer', expanded);
  }
  const t = expanded ? expansion : smooth(.2, .88, expansion);
  layer.style.setProperty('--transfer-weight', smooth(.04, .2, expansion) * 100 + '%');
  if (expanded) drawPanel(t, lyrics, record);

  // 面板直接传递进度；另外两种入口从移动的播放环上沿向两侧展开。
  const fromX = expanded ? start.x : mix(mini.x, play.x, expansion);
  const fromY = expanded ? start.y : mix(mini.y, play.y, expansion) - 14;
  const x = mix(fromX, goal.x, t);
  const y = mix(fromY, goal.y, t);
  const width = mix(expanded ? start.w : 0, goal.w, t);
  line.style.transform = `translate3d(${x - width / 2}px,${y - 2}px,0)`;
  line.style.width = width + 'px';
  line.style.opacity = expanded ? 1 : smooth(.2, .46, expansion);
  fill.style.width = progress.style.width;
  dot.style.left = progress.style.width;
  dot.style.opacity = expanded ? 1 : smooth(.48, .8, expansion);
}
