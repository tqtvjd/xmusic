import './dock-panel.css';
import './player-interaction.css';

const host = document.getElementById('phone');
const dock = host.querySelector('.bottom-dock');
const nav = dock.querySelector('.bottom-nav');
const player = dock.querySelector('.mini-player-wrap');
const extraControls = player.querySelectorAll('.mini-queue-btn');
const panel = document.getElementById('dock-panel');
const record = host.querySelector('.mini-open');
const favorite = document.getElementById('dock-favorite');
const title = document.getElementById('dock-title');
const artist = document.getElementById('dock-artist');
const expanded = () => host.classList.contains('dock-expanded');

// 使用播放页的矢量图，动作直接复用已有队列、收藏和播放逻辑。
for (const [id, selector] of Object.entries({
  favorite:'#fp-fav-btn', prev:'.transport-row [onclick="prevTrack()"]',
  next:'.transport-row [onclick="nextTrack()"]', queue:'.transport-row [onclick="openQueueSheet()"]'
})) {
  const icon = host.querySelector(selector + ' svg').cloneNode(true);
  icon.setAttribute('aria-hidden', 'true');
  document.getElementById('dock-' + id).append(icon);
}

export function renderDockTrack(name, singer, saved) {
  const artistText = (singer || '').trim();
  const hasArtist = artistText.length > 0;
  title.textContent = name;
  artist.textContent = artistText;
  artist.hidden = !hasArtist;
  panel.querySelector('.dock-track').setAttribute(
    'aria-label',
    hasArtist ? `打开全屏播放，${name}，${artistText}` : `打开全屏播放，${name}`
  );
  favorite.setAttribute('aria-pressed', String(saved));
  favorite.setAttribute('aria-label', saved ? '取消收藏' : '收藏');
}

// 与播放图层复用同一帧的进度。退场即禁用，回程只开放已显现、接近落位的控件。
// 播放键始终跟随唱片移动，不参与整行禁用。
export function syncDockTargets() {
  const split = host.classList.contains('dock-split');
  const progress = Number(getComputedStyle(host).getPropertyValue('--dock-progress'));
  const fold = Number(getComputedStyle(dock).getPropertyValue('--dock-fold'));
  const blockTabs = host.classList.contains('nav-hidden') || progress > .08 || (split && fold < .92);
  const blockExtras = split || fold > .06;
  if (nav.inert !== blockTabs) nav.inert = blockTabs;
  for (const button of extraControls) {
    if (button.inert !== blockExtras) button.inert = blockExtras;
  }
}

// 路由只传可见性和用户偏好。底栏自身维护常驻播放行、导航和面板的状态。
export function syncPlayerDock({ showTabs, showPlayer, compactNav }) {
  const split = showTabs && showPlayer && compactNav;
  host.classList.toggle('nav-hidden', !showTabs);
  host.classList.toggle('mini-visible', showPlayer);
  host.classList.toggle('has-mini', showPlayer);
  host.classList.toggle('compact-nav', compactNav);
  host.classList.toggle('dock-split', split);
  player.inert = !showPlayer;
  syncDock(expanded());
  syncDockTargets();
}

function syncDock(open) {
  const compact = host.classList.contains('dock-split');
  const visible = compact && open;
  host.classList.toggle('dock-expanded', visible);
  if (!visible && drag) clearPull();
  panel.inert = !visible;
  record.setAttribute('aria-label', compact ? (visible ? '收起迷你播放器' : '展开迷你播放器') : '打开全屏播放');
  if (compact) {
    record.setAttribute('aria-controls', panel.id);
    record.setAttribute('aria-expanded', String(visible));
    record.setAttribute('aria-description', '点击切换迷你面板，上滑打开全屏播放');
  } else {
    record.removeAttribute('aria-controls');
    record.removeAttribute('aria-expanded');
    record.removeAttribute('aria-description');
  }
}

record.addEventListener('click', () => {
  if (host.classList.contains('dock-split')) syncDock(!expanded());
  else showPlayer();
});
function frontmost() {
  return expanded() && !host.querySelector('.full-player.active,.scrim.active,.overlay-screen.active');
}
host.addEventListener('keydown', event => {
  if (event.key === 'Escape' && frontmost()) {
    syncDock(false);
    record.focus({ preventScroll:true });
  }
});
// 保留内容原有点击与滚动，不增加遮罩，不打断播放。
host.addEventListener('click', event => {
  if (!event.target.closest('.bottom-dock') && frontmost()) syncDock(false);
}, true);
for (const screen of host.querySelectorAll('.screen')) {
  let start = 0;
  screen.addEventListener('scroll', () => {
    if (!expanded() || !screen.classList.contains('active')) return;
    if (screen.scrollTop - start > 24 && frontmost()) syncDock(false);
    start = Math.min(start, screen.scrollTop);
  }, { passive:true });
  record.addEventListener('click', () => { start = screen.scrollTop; });
}

// 进度条独占拖动手势。慢拉以位移为准，轻甩只采纳松手前的下行速度。
let drag;
panel.addEventListener('pointerdown', event => {
  if (!event.isPrimary || event.button !== 0 || drag || event.target.closest('.dock-timeline')) return;
  drag = { id:event.pointerId, x:event.clientX, y:event.clientY, distance:0, time:event.timeStamp, speed:0 };
});
panel.addEventListener('pointermove', event => {
  if (drag?.id !== event.pointerId) return;
  // 曲名区上划交给全屏手势。丢弃面板候选，避免接管后收不到松手事件。
  if (!panel.hasPointerCapture(drag.id) && event.clientY < drag.y - 5) {
    clearPull();
    return;
  }
  const dy = Math.max(0, event.clientY - drag.y);
  if (!panel.hasPointerCapture(drag.id)) {
    if (dy < 7 || dy < Math.abs(event.clientX - drag.x)) return;
    panel.setPointerCapture(drag.id);
    panel.classList.add('following');
  }
  const dt = event.timeStamp - drag.time;
  if (dt > 0) drag.speed = .25 * drag.speed + .75 * (dy - drag.distance) / dt;
  drag.time = event.timeStamp;
  drag.distance = dy;
  panel.style.setProperty('--pull', Math.min(1, dy / 68));
});
function clearPull() {
  const { id } = drag;
  drag = null;
  if (panel.hasPointerCapture(id)) panel.releasePointerCapture(id);
  panel.classList.remove('following');
  panel.style.removeProperty('--pull');
}
function release(event) {
  if (drag?.id !== event.pointerId) return;
  const flick = drag.distance >= 16 && drag.speed >= .55 && event.timeStamp - drag.time < 80;
  const dismiss = event.type === 'pointerup' && (drag.distance >= 34 || flick);
  clearPull();
  if (dismiss) syncDock(false);
}
panel.addEventListener('pointerup', release);
panel.addEventListener('pointercancel', release);
// 触屏按下时子按钮会隐式捕获指针，移交给面板时它的失捕事件也会冒泡。
panel.addEventListener('lostpointercapture', event => {
  if (event.target === panel) release(event);
});
