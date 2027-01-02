import './player.css';
import { celebrate } from '../../components/Fireworks.js';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { trackPlaceholder, SOURCES, TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

import { openQueueSheet } from './queue-sheet.js';
import { resolveSwitchSourcePlatform } from './switch-source-dialog.js';
import { renderWeakQualityHint } from './network-banner.js';
import { closeCoverEffectsPopover, ensureWaveMotionLoop } from './cover-effects.js';
import { renderDockTrack, syncDockTargets } from './dock-panel.js';
import { measureSurface, drawSurface } from './player-surface.js';
import { measureTransfer, drawTransfer } from './panel-transfer.js';
import { paintAlbum } from './album.js';

function renderMiniAndFullPlayer() {
  const t = findTrackById(state.currentTrackId);
  const noteSvg = `<svg viewBox="0 0 24 24" fill="rgba(255,255,255,0.88)"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>`;

  if (!shared.cover.firstChild) shared.cover.innerHTML = noteSvg;
  paintAlbum(shared.cover, t, trackPlaceholder(t));
  shared.title.firstElementChild.textContent = maybeLong(t.name);
  shared.artist.firstElementChild.textContent = t.artist;
  shared.artist.lastElementChild.textContent = ` · ${t.album}`;
  const miniArtistEl = document.getElementById('mini-artist');
  const artistText = (t.artist || '').trim();
  const hasArtist = artistText.length > 0;
  document.getElementById('mini-title').textContent = maybeLong(t.name);
  miniArtistEl.textContent = artistText;
  miniArtistEl.hidden = !hasArtist;
  renderPlaybackNotice();
  document.getElementById('fp-title').textContent = maybeLong(t.name);
  const album = document.createElement('span');
  album.textContent = ` · ${t.album}`;
  document.getElementById('fp-artist').replaceChildren(t.artist, album);
  const favBtn = document.getElementById('fp-fav-btn');
  const isFav = state.favoriteIds.includes(t.id);
  renderDockTrack(maybeLong(t.name), t.artist, isFav);
  const favLabel = isFav ? '取消收藏（长按选择分组）' : '收藏（长按选择分组）';
  favBtn.style.color = isFav ? 'var(--color-primary)' : 'var(--color-on-surface-variant)';
  favBtn.setAttribute('aria-pressed', String(isFav));
  favBtn.setAttribute('aria-label', favLabel);
  favBtn.setAttribute('title', favLabel);
  const favSvg = favBtn.querySelector('svg');
  if (favSvg) {
    favSvg.setAttribute('fill', isFav ? 'currentColor' : 'none');
  }
  const lyricsFavBtn = document.getElementById('fp-lyrics-fav-btn');
  if (lyricsFavBtn) {
    lyricsFavBtn.style.color = isFav ? 'var(--color-primary)' : 'var(--color-on-surface-variant)';
    lyricsFavBtn.setAttribute('aria-pressed', String(isFav));
    lyricsFavBtn.setAttribute('aria-label', favLabel);
    lyricsFavBtn.setAttribute('title', favLabel);
    const lyricsFavSvg = lyricsFavBtn.querySelector('svg');
    if (lyricsFavSvg) {
      lyricsFavSvg.setAttribute('fill', isFav ? 'currentColor' : 'none');
    }
  }
  ensureWaveMotionLoop();
  document.getElementById('fp-mini-title').textContent = maybeLong(t.name);
  document.getElementById('fp-mini-artist').textContent = t.artist;
  const effectiveQualityKey = state.weakDowngradedTrackId === t.id
    ? (state.weakDowngradedQuality || '128k')
    : state.quality;
  const quality = qualities.find(q => q.k === effectiveQualityKey) || qualities[0];
  document.getElementById('fp-quality-btn').innerHTML = `<span class="fp-quality-badge">${quality.badge}</span>`;
  renderWeakQualityHint(t);
  const speedBtn = document.getElementById('fp-speed-btn');
  if (speedBtn) {
    const speedLabel = `${state.playbackSpeed.toFixed(2).replace(/\.00$/, '.0').replace(/(\.\d)0$/, '$1')}x`;
    speedBtn.textContent = speedLabel;
    speedBtn.classList.toggle('active', state.playbackSpeed !== 1.0);
  }
  const sourceBtn = document.getElementById('fp-source-label');
  if (sourceBtn) {
    if (t.isLocal || t.platform === '本地') {
      sourceBtn.classList.remove('switched');
      sourceBtn.setAttribute('title', '查看本地文件信息');
      sourceBtn.onclick = () => globalThis.openLocalTrackInfoDialog?.(t.id);
      sourceBtn.innerHTML = `<span>本地音乐 · ${escapeHtml(t.quality || 'HQ')}</span>`;
    } else {
      const switchedPlatform = state.switchedTrackPlatforms[t.id];
      const effectivePlatform = switchedPlatform || t.platform;
      const platformMeta = resolveSwitchSourcePlatform(effectivePlatform);
      const label = switchedPlatform
        ? `已换源 · ${platformMeta.short}`
        : platformMeta.alias;
      sourceBtn.classList.toggle('switched', Boolean(switchedPlatform));
      sourceBtn.setAttribute('title', '点击手动换源播放');
      sourceBtn.onclick = () => openSwitchSourceDialog();
      sourceBtn.innerHTML = `<span>${escapeHtml(label)}</span>${ICONS.switchSourceAction}`;
    }
  }

  renderLyricLines();
  updatePlaybackUi();
  globalThis.syncCommentEntryVisibility?.();
  globalThis.onCommentCurrentTrackChanged?.();

  const pausePath = '<rect x="6" y="5" width="4.2" height="14" rx="2.1"/><rect x="13.8" y="5" width="4.2" height="14" rx="2.1"/>';
  const playPath = '<path d="M8.5 6.8v10.4c0 .95 1.05 1.52 1.84 1l7.9-5.2a1.2 1.2 0 0 0 0-2l-7.9-5.2c-.79-.52-1.84.05-1.84 1z"/>';
  document.getElementById('mini-play-icon').innerHTML = state.isPlaying ? pausePath : playPath;
  phoneFrame.classList.toggle('is-playing', state.isPlaying);
  document.getElementById('fp-play-icon').innerHTML = state.isPlaying ? pausePath : playPath;
  const icon = state.isPlaying ? pausePath : playPath;
  if (shared.symbol.dataset.pose !== String(state.isPlaying)) {
    shared.symbol.dataset.pose = String(state.isPlaying);
    shared.symbol.innerHTML = icon;
  }
  layoutPlayer();
}

/* 共享元素始终留在手机容器里。页面只提供布局锚点，不在转场时克隆和交接。 */
const phoneFrame = document.getElementById('phone');
const fullPlayer = document.getElementById('full-player');
const playerArt = document.getElementById('player-art');
const part = selector => playerArt.querySelector(selector);
const shared = {
  disc: part('.shared-record'), grooves: part('.record-grooves'), halo: part('.shared-halo'),
  sleeve: part('.shared-sleeve'), cover: part('#shared-cover'), arm: part('.fp-tonearm'),
  title: part('.shared-title'), artist: part('.shared-artist'),
  play: part('.shared-play'), symbol: part('.play-symbol'), ring: part('.mini-ring-svg'),
  next: part('.shared-next'), queue: part('.shared-queue')
};
const miniButtons = [...phoneFrame.querySelectorAll('.mini-ring-btn,.mini-queue-btn')];
const transport = [...fullPlayer.querySelectorAll('.transport-row button')];
const fullButtons = transport.slice(2);
shared.next.append(fullButtons[1].querySelector('svg').cloneNode(true));
shared.queue.append(fullButtons[2].querySelector('svg').cloneNode(true));
const coverStage = document.getElementById('fp-cover-stage');
const backdropArt = fullPlayer.querySelector('.fp-backdrop-art');
const lyricStage = document.getElementById('fp-lyrics-stage');
const pages = fullPlayer.querySelector('.fp-pages');
const reduceMotion = matchMedia('(prefers-reduced-motion: reduce)');
const clamp01 = v => Math.max(0, Math.min(1, v));
const mix = (a, b, t) => a + (b - a) * t;
function smooth(lo, hi, value) {
  const t = clamp01((value - lo) / (hi - lo));
  return t * t * (3 - 2 * t);
}

// 坐标由迷你、封面、歌词三个布局的权重决定，第三个目标也能从当前帧接续。
const poses = { mini: [1, 0, 0], cover: [0, 1, 0], lyrics: [0, 0, 1] };
// 在进入时记录实际可见的起点。二级页即使开启精简导航也使用完整播放条。
const coverTravel = {
  standard: { open:400, close:340 },
  collapsed: { open:420, close:360 },
  expanded: { open:380, close:340 }
};
let entryMode = 'standard', movingFromDock = false;
function dockLayout() {
  if (!phoneFrame.classList.contains('dock-split')) return 'standard';
  return phoneFrame.classList.contains('dock-expanded') ? 'expanded' : 'collapsed';
}
function travelTime(from, to) {
  if (to === 'mini') return from === 'lyrics' ? 320 : coverTravel[entryMode].close;
  if (from === 'mini') return to === 'lyrics' ? 360 : coverTravel[entryMode].open;
  return to === 'lyrics' ? 380 : 420;
}
const zero = [0, 0, 0];
let playerPage = 'mini', lastDetail = 'cover';
let weights = poses.mini, artistWeights = poses.mini;
let velocity = zero, artistVelocity = zero;
let playerMotion = null, drag = null;
let anchors, vinylAngle = 0, lastFrameTime = performance.now();
let armDown = 0;
const blend = (v, m, c, l) => v[0] * m + v[1] * c + v[2] * l;

function getPlayerPage() { return playerPage; }

function layoutPlayer(dockOnly = false) {
  const origin = phoneFrame.getBoundingClientRect();
  function box(node) {
    const el = typeof node === 'string' ? phoneFrame.querySelector(node) : node;
    const r = el.getBoundingClientRect();
    return { x: r.left - origin.left, y: r.top - origin.top, w: r.width, h: r.height,
      cx: r.left - origin.left + r.width / 2, cy: r.top - origin.top + r.height / 2 };
  }
  // 进出内容页时只重测正在移动的播放行，不反复读取全屏布局、重绘唱针材质。
  if (dockOnly === true && anchors) {
    anchors.art[0] = box('#mini-vinyl');
    anchors.title[0] = box('#mini-title');
    const miniArtistNode = phoneFrame.querySelector('#mini-artist');
    anchors.artist[0] = miniArtistNode && !miniArtistNode.hidden
      ? box(miniArtistNode)
      : { ...anchors.title[0], w: 0, h: 0 };
    anchors.mini = miniButtons.map(box);
    syncDockTargets();
    if (!playerMotion) drawPlayer();
    return;
  }
  const toolbar = box('.fp-topbar');
  const panel = movingFromDock && entryMode === 'expanded';
  const dockArtistSelector = panel ? '#dock-artist' : '#mini-artist';
  const dockArtistNode = phoneFrame.querySelector(dockArtistSelector);
  const titleAnchors = [panel ? '#dock-title' : '#mini-title', '#fp-title', '#fp-mini-title'].map(box);
  anchors = {
    art: ['#mini-vinyl', '.fp-vinyl-halo', '#fp-mini-cover'].map(box),
    title: titleAnchors,
    artist: [
      dockArtistNode && !dockArtistNode.hidden ? box(dockArtistNode) : { ...titleAnchors[0], w: 0, h: 0 },
      box('#fp-artist'),
      box('#fp-mini-artist')
    ],
    mini: miniButtons.map(box), full: fullButtons.map(box),
    titleWidth: shared.title.firstElementChild.offsetWidth, artistWidth: shared.artist.firstElementChild.offsetWidth,
    albumWidth: shared.artist.lastElementChild.offsetWidth,
    toolbarBottom: toolbar.y + toolbar.h,
    width: origin.width, actions: box('.fp-lyric-actions')
  };
  if (movingFromDock) {
    measureSurface(entryMode);
    measureTransfer();
  }
  layoutDecor();
  drawPlayer();
}

// 只按封面页最终布局定位背景，不使用转场中的唱片坐标。
function layoutDecor() {
  // 页面按剩余高度分配唱片空间。宽屏装饰可借用上下留白，但不得侵入曲名区。
  const art = anchors.art[1];
  const diameter = state.skinCoverRatio < 1 ? Math.min(1.15, anchors.width * .71 / 254) : 1;
  const clearance = 2 * Math.min(art.cy - anchors.toolbarBottom - 6, anchors.title[1].y - art.cy - 8);
  const scale = Math.max(.01, Math.min(diameter, clearance / 272));
  anchors.recordScale = scale;
  coverStage.style.setProperty('--record-scale', scale);
  // 歌词模式会重排工具栏，淡出期间沿用上次封面布局。
  if (fullPlayer.classList.contains('lyrics-mode')) return;
  const size = 272 * scale;
  place(backdropArt, art.cx, art.cy, size, 272);
  const center = anchors.art[1].cy;
  const canvasTop = center - size * .78;
  const top = Math.max(anchors.toolbarBottom, canvasTop);
  const height = Math.min(size * 1.34, Math.max(0, anchors.title[1].y - 12 - top) / .88);
  backdropArt.style.setProperty('--decor-offset', (top - canvasTop) / scale + 'px');
  backdropArt.style.setProperty('--decor-height', height / scale + 'px');
  // 以光环上沿为原点，按工具栏下方可用空间安排烟花。
  const room = (center - size / 2 - anchors.toolbarBottom) / scale;
  backdropArt.style.setProperty('--firework-room', Math.max(0, Math.min(62, room)) + 'px');
  backdropArt.classList.toggle('compact-decor', center - size / 2 - top < size * .17);
}

function place(el, x, y, diameter, base) {
  el.style.transform = `translate3d(${x - base / 2}px,${y - base / 2}px,0) scale(${diameter / base})`;
}
const coord = (boxes, key, v) => blend(v, boxes[0][key], boxes[1][key], boxes[2][key]);

// 切换材质时只刷新唱片，不重新测量正在过渡的控制键和歌词。
document.addEventListener('skinpaint', () => {
  if (!anchors) return;
  layoutDecor();
  drawRecord();
});

function drawRecord() {
  const [mini, cover, lyrics] = weights;
  const art = anchors.art;
  // 两段弧线分别绕过下方歌名和左上角的歌词标题，圆心始终重合。
  const compact = movingFromDock && entryMode !== 'standard';
  const arcX = cover * (mini * (art[1].cx - art[0].cx) * (compact ? .95 : .76)
    + lyrics * (art[1].cx - art[2].cx));
  const lift = Math.min(230, (art[0].cy - art[1].cy) * .52);
  // 从右下角去歌词页时，先从文字下方绕到左边，再沿左侧对齐小封面。
  const lyricEntry = compact && lyrics > 0 && cover === 0;
  const y = coord(art, 'cy', weights) - cover * (mini * lift + lyrics * 118)
    + (lyricEntry ? 34 * smooth(.28,.62,lyrics) * (1 - smooth(.78,1,lyrics)) : 0);
  const image = blend(weights, 32, 172, 44);
  const disc = image + 16 * mini + 82 * cover;
  const scale = blend(weights, art[0].w / 48, anchors.recordScale, 1);
  const edge = disc * scale / 2 + 5;
  const center = lyricEntry ? mix(art[0].cx,art[2].cx,smooth(.19,.8,lyrics)) : coord(art, 'cx', weights) - arcX;
  const x = Math.max(edge, Math.min(anchors.width - edge, center));
  place(shared.halo, x, y, (disc + cover * 18) * scale, 272);
  place(shared.disc, x, y, disc * scale, 254);
  // 装饰缩放只影响唱片内部封面，保留原手势和共享元素锚点。
  place(shared.sleeve, x, y, image * scale, 172);
  if (state.skinId !== 'default') {
    shared.sleeve.style.setProperty('--cover-scale', 1 - cover * (1 - state.skinCoverRatio));
    shared.sleeve.style.setProperty('--frame-opacity', cover);
  } else {
    shared.sleeve.style.removeProperty('--cover-scale');
    shared.sleeve.style.removeProperty('--frame-opacity');
  }
  shared.halo.style.opacity = smooth(.47, .96, cover);
  shared.disc.style.opacity = 1 - smooth(.86, 1, lyrics);
  shared.grooves.style.opacity = smooth(.05, .9, cover);
  shared.arm.style.opacity = smooth(.74, .96, cover);
  // 转轴随盘面等比外移，SVG 视口内的轴心偏移保持固定。
  const decorated = state.skinCoverRatio < 1;
  const pivotX = (decorated ? 134 : 131) * scale;
  const pivotY = (decorated ? 92 : 96) * scale;
  shared.arm.style.translate = `${art[1].cx + pivotX - 80}px ${art[1].cy - pivotY - 55}px`;
  shared.arm.style.scale = scale;
  shared.arm.style.setProperty('--arm-scale', decorated ? 1 / 1.15 : 1);
  return { x, y, r:disc * scale / 2 };
}

function drawLabels() {
  const [mini, cover, lyrics] = weights;
  const labels = anchors.title;
  const byline = anchors.artist;
  const expansion = 1 - mini;
  const arc = cover * lyrics * (anchors.art[1].w - anchors.art[2].w);
  // 收起胶囊没有文字，在对应目标位置浮现，不让文案横穿唱片。
  const collapsed = movingFromDock && entryMode === 'collapsed';
  const panel = movingFromDock && entryMode === 'expanded';
  const target = lastDetail === 'lyrics' ? poses.lyrics : poses.cover;
  const path = collapsed ? target : weights;
  const titleY = coord(labels, 'cy', path) + (collapsed ? 12 * (1 - smooth(.46,.87,expansion)) : 0);
  const titleX = coord(labels, 'x', path) + arc;
  const size = blend(path, panel ? 15 : 14, 22, 15);
  // 歌手有独立的延迟，反向时限制最小行距。
  const stagger = smooth(0, .24, expansion) * (1 - expansion);
  const artistPath = coord(byline, 'x', path) + arc;
  const baseline = coord(byline, 'cy', path);
  const artistY = baseline + (collapsed ? 8 * (1 - smooth(.54,.92,expansion)) :
    Math.min(8 * stagger, Math.max(0,coord(byline, 'cy', artistWeights) - baseline)));
  function label(el, x, cy, width, scale, natural) {
    const limit = Math.min(width, anchors.width - x - 16) / scale;
    el.style.transform = `translate3d(${x}px,calc(${cy}px - 50%),0) scale(${scale})`;
    el.style.width = Math.max(0, limit) + 'px';
    el.classList.toggle('clipped', natural > limit + .5);
  }
  shared.title.style.fontWeight = Math.round(700 - (panel ? 0 : path[0] * 100));
  // 长标题沿实际可用宽度渐隐，进入歌词标题栏时避开工具按钮。
  const titleWidth = coord(labels, 'w', path);
  const beforeTools = Math.min(titleWidth, anchors.actions.x - titleX - 8);
  const yFromTools = titleY - anchors.actions.y - anchors.actions.h;
  const available = mix(beforeTools, titleWidth, smooth(15, 50, yFromTools));
  label(shared.title, titleX, titleY, available, size / 22, anchors.titleWidth);
  const album = shared.artist.lastElementChild;
  album.style.opacity = smooth(.72, .98, artistWeights[1]);
  const artistScale = blend(path, 12, 15, 12) / 15;
  label(shared.artist, artistPath, artistY, coord(byline, 'w', path), artistScale,
    anchors.artistWidth + (artistWeights[1] > .72 ? anchors.albumWidth : 0));
}

function drawControls(expansion) {
  const fill = smooth(.32, .65, expansion);
  [shared.play, shared.next, shared.queue].forEach((node, i) => {
    const a = anchors.mini[i], b = anchors.full[i];
    const x = mix(a.cx, b.cx, expansion), y = mix(a.cy, b.cy, expansion);
    if (i === 0) {
      place(node, x, y, 64, 64);
      node.style.setProperty('--fill', fill);
      node.style.setProperty('--diameter', mix(.5, 1, expansion));
      node.style.setProperty('--ink', fill * 100 + '%');
      shared.symbol.style.transform = `scale(${mix(16 / 30, 1, expansion)})`;
      shared.ring.style.opacity = 1 - smooth(.2, .68, expansion);
    } else {
      const ratio = i === 1 ? 24 / 28 : 24 / 22;
      if (movingFromDock && entryMode === 'collapsed') {
        const playX = mix(anchors.mini[0].cx,anchors.full[0].cx,expansion);
        place(node, i === 1 ? Math.max(b.cx, playX + 44) : b.cx, b.cy, 40, 40);
      } else place(node, x, y, 40 * mix(ratio, 1, expansion), 40);
      node.style.color = expansion > .55 ? 'var(--color-on-surface-variant)' : 'inherit';
    }
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

const fades = {
  quick: fullPlayer.querySelector('.fp-quick-actions'),
  notices: fullPlayer.querySelectorAll('#fp-weak-quality-hint,#full-playback-notice'),
  top: fullPlayer.querySelector('.fp-topbar'),
  other: transport.slice(0, 2), time: fullPlayer.querySelector('.time-row'),
  progress: fullPlayer.querySelector('.slider-bar'), preview: fullPlayer.querySelector('.fp-lyric-preview'),
  favorite: document.getElementById('fp-fav-btn'), actions: fullPlayer.querySelector('.fp-lyric-actions'),
  text: document.getElementById('lyrics-scroll')
};
function drawPlayer() {
  const [mini, cover, lyrics] = weights;
  const expansion = 1 - mini;
  const active = playerArt.classList.contains('moving');
  const collapsed = movingFromDock && entryMode === 'collapsed';
  const panel = movingFromDock && entryMode === 'expanded';
  drawSurface(entryMode, expansion, movingFromDock);
  backdropArt.style.opacity = smooth(.58, .95, cover);
  syncPlayerInteraction(active, expansion);
  if (movingFromDock) {
    playerArt.style.setProperty('--entry-ink', smooth(.025,.135,expansion) * 100 + '%');
    playerArt.style.setProperty('--entry-cover', smooth(.04,.35,expansion));
  } else {
    playerArt.style.removeProperty('--entry-ink');
    playerArt.style.removeProperty('--entry-cover');
  }
  const record = drawRecord();
  drawLabels();
  drawControls(expansion);
  // 窄屏先留足文字宽度，再依次引入歌手和两个操作。反向时沿相同路径收回。
  const room = anchors.mini[1].w / Math.max(1, anchors.mini[0].w);
  const full = smooth(.12,.55,expansion);
  const textRoom = Math.max(smooth(42, 74, anchors.title[0].w), smooth(.78, 1, room));
  const title = panel ? 1 : collapsed ? smooth(.62,.88,expansion) : Math.max(full, smooth(.08, .34, room) * textRoom);
  const artist = panel ? 1 : collapsed ? smooth(.7,.94,expansion) : Math.max(full, smooth(.14, .4, room) * textRoom);
  shared.title.style.opacity = title;
  shared.artist.style.opacity = artist;
  shared.title.style.translate = (title - 1) * 4 + 'px';
  shared.artist.style.translate = (artist - 1) * 4 + 'px';
  const next = collapsed ? smooth(.69,.91,expansion) : Math.max(full, smooth(.42, .75, room));
  const queue = collapsed ? smooth(.82,.99,expansion) : Math.max(full, smooth(.55, .9, room));
  shared.next.style.opacity = next;
  shared.queue.style.opacity = queue;
  shared.next.style.scale = mix(.92, 1, next);
  shared.queue.style.scale = mix(.92, 1, queue);
  // 工具行最后出现，避免穿过唱片及歌手；歌词与封面互切时保持底部控件稳定。
  const tools = smooth(.76,.98,expansion);
  fades.quick.style.opacity = tools;
  fades.quick.style.translate = '0 ' + (1 - tools) * 6 + 'px';
  for (const el of fades.notices) el.style.opacity = tools;
  fades.top.style.opacity = smooth(.62,.9,expansion);
  fades.other[0].style.opacity = smooth(.74,.97,expansion);
  fades.other[1].style.opacity = smooth(.65,.9,expansion);
  fades.other[1].style.translate = collapsed ? (1 - smooth(.56,.94,expansion)) * 12 + 'px' : '';
  fades.time.style.opacity = smooth(.68,.94,expansion);
  fades.progress.style.opacity = smooth(.5,.88,expansion);
  fades.preview.style.opacity = smooth(.74, 1, cover);
  fades.favorite.style.opacity = smooth(.52, 1, cover);
  fades.actions.style.opacity = smooth(.56, 1, lyrics);
  fades.text.style.opacity = smooth(movingFromDock ? .63 : .35, .98, lyrics);
  const inset = Math.min(100, mini * 162 + cover * 86);
  fades.text.style.setProperty('--lyric-cut', inset + '%');
  drawTransfer(entryMode, expansion, movingFromDock, lyrics, record);
}
// 三次 Hermite 插值保留切换目标或松手瞬间的速度，终点速度为零。
function samplePath(from, speed, to, elapsed, duration) {
  const t = clamp01(elapsed / duration);
  const ease = t * t * (3 - 2 * t);
  const tangent = t * (1 - t) ** 2;
  const values = from.map((v, i) => mix(v, to[i], ease) + duration * speed[i] * tangent);
  const rates = from.map((v, i) => (to[i] - v) * 6 * t * (1 - t) / duration + speed[i] * (1 - t) * (1 - 3 * t));
  return [values, rates];
}

function setPlayerTarget(target) {
  if (!movingFromDock && (drag?.active || playerPage === 'mini' || target === 'mini')) {
    entryMode = dockLayout();
    movingFromDock = true;
  }
  if (target !== 'mini') lastDetail = target;
  if (!state.isFullPlayerOpen && target !== 'mini') updateSleepTimer();
  playerPage = target;
  state.isFullPlayerOpen = target !== 'mini';
  fullPlayer.classList.add('active');
  playerArt.classList.remove('docked');
  playerArt.classList.add('moving');
  pages.classList.add('switching');
  if (target !== 'mini') {
    const lyrics = target === 'lyrics';
    const entering = lyrics && !lyricStage.classList.contains('active');
    fullPlayer.classList.toggle('lyrics-mode', lyrics);
    if (lyrics) closeCoverEffectsPopover();
    coverStage.classList.toggle('hidden', lyrics);
    lyricStage.classList.toggle('active', lyrics);
    if (entering) {
      resetLastHighlightedLyric();
      updatePlaybackUi();
    }
  } else {
    closeCoverEffectsPopover();
    closePlayerMoreSheet();
  }
  ensureWaveMotionLoop();
}

function settlePlayer() {
  const resetPanel = movingFromDock && entryMode === 'expanded' && playerPage === 'mini';
  movingFromDock = false;
  playerMotion = null;
  velocity = artistVelocity = zero;
  weights = artistWeights = poses[playerPage];
  pages.classList.remove('switching');
  fullPlayer.classList.toggle('active', state.isFullPlayerOpen);
  playerArt.classList.remove('moving');
  playerArt.classList.toggle('docked', !state.isFullPlayerOpen);
  ensureWaveMotionLoop();
  if (resetPanel) layoutPlayer();
  else drawPlayer();
}

function showPlayer(target = lastDetail, instant = false) {
  const from = playerPage;
  // 时间显示模式只在「本次进入全屏」内有效：仅从迷你切换到全屏时重置，
  // 封面↔歌词共用 showPlayer，不能在这里重置。
  if (from === 'mini' && target !== 'mini') {
    state.durationDisplayMode = 'total';
    // 复位后必须立刻刷新一次：暂停态没有播放 tick，不能等下一次进度刷新。
    updatePlaybackUi();
  }
  const dock = target === 'mini' || from === 'mini';
  const skip = instant || document.hidden || reduceMotion.matches ||
    (dock && !phoneFrame.classList.contains('mini-visible'));
  if (!skip && !drag && target === from && (playerMotion || weights === poses[target])) return;
  if (drag) clearDrag();
  setPlayerTarget(target);
  layoutPlayer();
  if (skip || (weights === poses[target] && artistWeights === poses[target])) {
    settlePlayer();
    return;
  }

  const to = poses[target];
  const distance = Math.max(...weights.map((v, i) => Math.abs(v - to[i])));
  const duration = travelTime(from, target) * Math.sqrt(Math.max(.09, distance));
  // 到达边界时限制惯性，避免快速反向造成黑胶过冲或文字越界。
  function limitSpeed(v, rates) {
    const factor = Math.min(1, ...rates.map((r, i) => !r ? 1 :
      3 * (r > 0 ? 1 - v[i] : v[i]) / (duration * Math.abs(r))));
    return rates.map(r => r * Math.max(0, factor));
  }
  playerMotion = {
    started: performance.now(), duration, to, from: weights, artistFrom: artistWeights,
    speed: limitSpeed(weights, velocity), artistSpeed: limitSpeed(artistWeights, artistVelocity),
    lag: artistVelocity.some(v => Math.abs(v) > .00001) ? 0 : Math.min(28, duration * .12)
  };
}

function tickPlayer(now) {
  requestAnimationFrame(tickPlayer);
  if (dockTransitions.size && (playerPage === 'mini' || playerMotion)) layoutPlayer(true);
  const dt = Math.max(0, Math.min(now - lastFrameTime, 100));
  lastFrameTime = now;
  if (state.isPlaying && !reduceMotion.matches) {
    vinylAngle = (vinylAngle + dt * .015) % 360;
    shared.cover.style.transform = `rotate(${vinylAngle}deg)`;
    if (playerArt.closest('[data-materials~="splitMini"]')) shared.disc.style.setProperty('--label-angle', vinylAngle + 'deg');
  }
  if (playerMotion) {
    const m = playerMotion, elapsed = now - m.started;
    if (elapsed >= m.duration) settlePlayer();
    else {
      [weights, velocity] = samplePath(m.from, m.speed, m.to, elapsed, m.duration);
      [artistWeights, artistVelocity] = samplePath(m.artistFrom, m.artistSpeed, m.to, elapsed - m.lag, m.duration - m.lag);
      drawPlayer();
    }
  }
  // 唱针只在唱片到位、正在播放时落下，暂停和离开唱片页都抬起。
  const goal = state.isPlaying ? smooth(.73, 1, weights[1]) : 0;
  if (armDown !== goal) {
    armDown = reduceMotion.matches ? goal : armDown + Math.sign(goal - armDown) * Math.min(Math.abs(goal - armDown), dt / 210);
    shared.arm.style.setProperty('--arm-lift', 1 - smooth(0, 1, armDown));
  }
}

function openFullPlayer(lyricsMode, instant = false) {
  showPlayer(lyricsMode ? 'lyrics' : 'cover', instant);
}
function closeFullPlayer(instant = false) { showPlayer('mini', instant); }
function toggleLyricsView(force) {
  const show = force ?? (playerPage !== 'lyrics');
  showPlayer(show ? 'lyrics' : 'cover');
}

// 只在层级改变时交接焦点和点击权。转场中两端的静态按钮均不拦截移动中的控件。
const underneath = phoneFrame.querySelectorAll('.app-viewport, #overlay-detail, .bottom-dock, #network-banner-wrap');
const suspendedLayers = new Set();
let interactionLayer, returnFocus;
function syncPlayerInteraction(active, expansion) {
  const layer = active ? 'moving' : expansion === 1 ? 'full' : 'mini';
  if (layer === interactionLayer) return;
  if (interactionLayer === 'mini') {
    const focus = document.activeElement;
    returnFocus = phoneFrame.contains(focus) && focus.matches(':focus-visible') ? focus : null;
  }
  interactionLayer = layer;
  phoneFrame.classList.toggle('player-transferring', active);
  if (layer === 'mini') {
    for (const node of suspendedLayers) node.inert = false;
    suspendedLayers.clear();
  } else {
    for (const node of underneath) {
      if (node.inert) continue;
      node.inert = true;
      suspendedLayers.add(node);
    }
  }
  fullPlayer.inert = Boolean(state.playerOrigin) || layer !== 'full';
  for (const overlay of phoneFrame.querySelectorAll('#overlay-album-detail, #overlay-artist-detail')) {
    overlay.inert = layer !== 'mini' && !state.playerOrigin;
  }
  if (!returnFocus || active) return;
  if (layer === 'full') {
    fullPlayer.querySelector('.fp-topbar button').focus({preventScroll:true});
  } else {
    if (returnFocus.isConnected) returnFocus.focus({preventScroll:true});
    returnFocus = null;
  }
}

// 共享层只在移动时接管播放键。其他控件落位后由实际按钮响应。
playerArt.addEventListener('click', event => {
  if (!drag?.active && event.target.closest('.shared-play')) togglePlay();
});
document.addEventListener('keydown', event => {
  if (event.key !== 'Escape' || event.isComposing || event.defaultPrevented || event.repeat ||
      !fullPlayer.classList.contains('active') || phoneFrame.querySelector('.scrim.active, #overlay-audio-effects.active')) return;
  event.preventDefault();
  event.stopPropagation();
  if (state.playerOrigin) closeArtistOrAlbumDetail();
  else if (state.coverEffectsPopoverOpen) closeCoverEffectsPopover();
  else if (drag?.active) showPlayer(drag.start);
  else closeFullPlayer();
}, true);

// 精简胶囊整个表面支持上划，面板只从歌曲信息起拖。时间轴和歌词正文沿用自己的手势。
let suppressClick = false;
function clearDrag() {
  const previous = drag;
  drag = null;
  phoneFrame.classList.remove('dragging');
  if (previous && phoneFrame.hasPointerCapture(previous.id)) phoneFrame.releasePointerCapture(previous.id);
}
phoneFrame.addEventListener('pointerdown', event => {
  if (!event.isPrimary || event.button !== 0 || drag) return;
  suppressClick = false;
  const target = event.target;
  if (!phoneFrame.classList.contains('mini-visible') || target.closest('input, .scrim, .lyrics-scroll')) return;
  const compact = target.closest('.dock-split .mini-player-wrap, .dock-expanded .dock-track');
  if (!compact && target.closest('button:not(.mini-open)')) return;
  const takeover = interactionLayer === 'moving' && (target === phoneFrame || playerArt.contains(target));
  if (!compact && !takeover && !target.closest('.mini-player, .fp-topbar, .fp-cover-stage, .fp-mini-header')) return;
  const detail = lastDetail;
  drag = { id: event.pointerId, x: event.clientX, y: event.clientY, start: playerPage, detail,
    time: event.timeStamp, lastY: event.clientY, speed: 0, active: false };
});
phoneFrame.addEventListener('pointermove', event => {
  if (!drag || drag.id !== event.pointerId) return;
  const dy = event.clientY - drag.y;
  if (!drag.active) {
    if (event.target.closest('#dock-panel.following')) { clearDrag(); return; }
    if (Math.abs(dy) < 6) return;
    if (Math.abs(dy) < Math.abs(event.clientX - drag.x) ||
        (weights[0] === 1 && dy > 0) || (weights[0] === 0 && dy < 0)) { clearDrag(); return; }
    phoneFrame.setPointerCapture(event.pointerId);
    drag.active = true;
    suppressClick = true;
    playerMotion = null;
    phoneFrame.classList.add('dragging');
    drag.distance = Math.max(220, phoneFrame.clientHeight * .48);
    drag.initial = weights;
    drag.artist = artistWeights;
    if (!reduceMotion.matches) {
      setPlayerTarget(drag.detail);
      layoutPlayer();
    }
  }
  const delta = event.timeStamp - drag.time;
  if (delta > 0) drag.speed = mix(drag.speed, (event.clientY - drag.lastY) / delta, .72);
  drag.lastY = event.clientY;
  drag.time = event.timeStamp;
  const initial = drag.initial[0];
  const m = clamp01(initial + dy / drag.distance);
  // 减少动态效果时保留手势判定，松手直接到目标，不进行中间插值。
  drag.progress = m;
  if (reduceMotion.matches) return;
  // 中途接手时保留两页当前的混合比例，拖回起点仍能回到原画面。
  function scrub(base) {
    if (m === initial) return base;
    const down = m > initial;
    const t = down ? (m - initial) / (1 - initial) : (initial - m) / initial;
    const end = down ? poses.mini : poses[drag.detail];
    return base.map((v, i) => mix(v, end[i], t));
  }
  weights = scrub(drag.initial);
  artistWeights = scrub(drag.artist);
  drawPlayer();
});

function releaseDrag(event) {
  // 触屏默认由按下的子元素捕获指针。转交给外框时，子元素先发出一次丢失事件。
  if (event.type === 'lostpointercapture' && event.target !== phoneFrame) return;
  if (!drag || drag.id !== event.pointerId) return;
  const d = drag;
  if (!d.active) { clearDrag(); return; }
  const speed = event.timeStamp - d.time > 90 ? 0 : d.speed;
  const projected = d.progress + speed * 135 / d.distance;
  const cancelled = event.type !== 'pointerup';
  const flick = Math.abs(speed) >= .5 && Math.abs(d.lastY - d.y) >= 24;
  const collapse = flick ? speed > 0 : projected >= .5;
  const target = cancelled ? d.start : (collapse ? 'mini' : d.detail);
  const v = cancelled ? 0 : Math.max(-.005, Math.min(.005, speed / d.distance));
  velocity = artistVelocity = [v, d.detail === 'cover' ? -v : 0, d.detail === 'lyrics' ? -v : 0];
  showPlayer(target);
}
for (const type of ['pointerup', 'pointercancel', 'lostpointercapture']) phoneFrame.addEventListener(type, releaseDrag);
// 在面板的外部点击处理之前拦住拖动产生的合成点击，取消时保留原展开状态。
document.addEventListener('click', event => {
  if (!suppressClick || event.detail === 0 || !phoneFrame.contains(event.target)) return;
  event.stopImmediatePropagation();
  event.preventDefault();
  suppressClick = false;
}, true);

function finishPlayerInteraction() {
  if (drag) showPlayer(drag.start, true);
  else if (playerMotion) settlePlayer();
}
document.addEventListener('visibilitychange', () => { if (document.hidden) finishPlayerInteraction(); });
reduceMotion.addEventListener('change', finishPlayerInteraction);
window.addEventListener('blur', finishPlayerInteraction);
const playerObserver = new ResizeObserver(layoutPlayer);
playerObserver.observe(phoneFrame);
playerObserver.observe(pages);
// 转场帧内先同步实际按钮与可见唱片。取消、反向和减少动效时，尺寸观察负责最终对齐。
const dockTransitions = new Set();
const dock = phoneFrame.querySelector('.bottom-dock');
function trackDockTransition(event) {
  const { target, propertyName } = event;
  if (target !== phoneFrame || event.pseudoElement ||
      (propertyName !== '--dock-progress' && propertyName !== '--nav-space')) return;
  if (event.type === 'transitionrun') dockTransitions.add(propertyName);
  else {
    dockTransitions.delete(propertyName);
    if (playerPage === 'mini' || playerMotion) layoutPlayer(true);
    else syncDockTargets();
  }
}
for (const type of ['transitionrun','transitionend','transitioncancel']) {
  phoneFrame.addEventListener(type, trackDockTransition);
}
const dockObserver = new ResizeObserver(() => {
  if (dockTransitions.size) return;
  if (playerPage === 'mini' || playerMotion) layoutPlayer(true);
  else syncDockTargets();
});
dockObserver.observe(dock);
dockObserver.observe(phoneFrame.querySelector('.mini-player'));
requestAnimationFrame(tickPlayer);

const fpArtistEl = document.getElementById('fp-artist');
if (fpArtistEl) {
  fpArtistEl.setAttribute('role', 'button');
  fpArtistEl.setAttribute('tabindex', '0');
  fpArtistEl.setAttribute('title', '查看歌手详情');
  const triggerArtist = () => {
    const track = currentTrack();
    if (!track || state.playbackError) return;
    globalThis.openArtistFromTrack?.(track.id);
  };
  fpArtistEl.addEventListener('click', (e) => {
    e.stopPropagation();
    triggerArtist();
  });
  fpArtistEl.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' || e.key === ' ') {
      e.preventDefault();
      triggerArtist();
    }
  });
}

function openPlayerMoreSheet() {
  closeCoverEffectsPopover();
  const scrim = document.getElementById('player-more-scrim');
  const sheet = document.getElementById('player-more-sheet');
  if (!scrim || !sheet) return;
  const speedLabel = `${state.playbackSpeed.toFixed(2).replace(/\.00$/, '.0').replace(/(\.\d)0$/, '$1')}x`;
  const t = currentTrack();
  const speedActive = state.playbackSpeed !== 1.0;

  const tiles = [
    {
      label: '加入歌单',
      active: false,
      onclick: "closePlayerMoreSheet();showProtoToast('已打开收藏分组选择')",
      icon: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="4" y="4" width="14" height="16" rx="2.5"/><path d="M8 9h6M8 13h4"/><circle cx="17.5" cy="17.5" r="3.5" fill="var(--color-surface)" stroke="currentColor" stroke-width="1.8"/><path d="M17.5 16v3M16 17.5h3" stroke-width="1.8"/></svg>`
    },
    {
      label: speedActive ? `倍速 ${speedLabel}` : '播放倍速',
      active: speedActive,
      onclick: "closePlayerMoreSheet();openSpeedDialog()",
      icon: `<span style="font-size:13px;font-weight:800;letter-spacing:-0.3px;">${speedLabel}</span>`
    },
    {
      label: '桌面歌词',
      active: Boolean(state.desktopLyricEnabled),
      onclick: "closePlayerMoreSheet();state.desktopLyricEnabled=!state.desktopLyricEnabled;renderSettings();showProtoToast(state.desktopLyricEnabled ? '已开启桌面歌词' : '已关闭桌面歌词')",
      icon: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><rect x="3.5" y="4.5" width="17" height="15" rx="3"/><path d="M7.5 9.5h5.5M7.5 13.5h3"/><circle cx="14.2" cy="15.5" r="1.7"/><path d="M15.9 15.5v-4.5h1.6"/></svg>`
    },
    {
      label: '蓝牙歌词',
      active: Boolean(state.bluetoothLyricEnabled),
      onclick: "closePlayerMoreSheet();state.bluetoothLyricEnabled=!state.bluetoothLyricEnabled;renderSettings();showProtoToast(state.bluetoothLyricEnabled ? '已开启蓝牙车载歌词' : '已关闭蓝牙车载歌词')",
      icon: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M7.5 7.8l9 8.2-4.5 4V4l4.5 4-9 8.2"/></svg>`
    },
    {
      label: '查看歌手',
      active: false,
      onclick: `closePlayerMoreSheet();openArtistFromTrack('${t.id}')`,
      icon: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="8" r="4"/><path d="M4.5 20a7.5 7.5 0 0 1 15 0"/></svg>`
    },
    ...(t.album ? [{
      label: '查看专辑',
      active: false,
      onclick: `closePlayerMoreSheet();openAlbumFromTrack('${t.id}')`,
      icon: `<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.6"/></svg>`
    }] : [])
  ];

  sheet.innerHTML = `
    <div class="sheet-handle"></div>
    <div class="fp-more-head">
      <div class="fp-more-title">歌曲：${escapeHtml(t.name)}</div>
      <button type="button" class="icon-btn" onclick="closePlayerMoreSheet()" aria-label="关闭更多操作">
        <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round"><path d="M6 6l12 12M18 6L6 18"/></svg>
      </button>
    </div>
    <div class="fp-more-grid">
      ${tiles.map(tile => `
        <button type="button" class="fp-more-tile ${tile.active ? 'active' : ''}" onclick="${tile.onclick}">
          <span class="fp-more-tile-box">${tile.icon}</span>
          <span class="fp-more-tile-label">${tile.label}</span>
        </button>
      `).join('')}
    </div>
  `;
  scrim.classList.add('active');
}

function closePlayerMoreSheet() {
  const scrim = document.getElementById('player-more-scrim');
  if (scrim) scrim.classList.remove('active');
}

const sleepTimerOptions = [[15, '15 分钟'], [30, '30 分钟'], [60, '60 分钟'], [0, '播完当前曲目']];
let sleepTimer = null;
let sleepTimerTick = null;

function updateSleepTimer() {
  if (sleepTimer?.deadline && sleepTimer.deadline <= performance.now()) {
    setSleepTimer(null);
    state.isPlaying = false;
    renderMiniAndFullPlayer();
    return;
  }
  let status = '未设置';
  if (sleepTimer?.deadline) {
    const seconds = Math.ceil((sleepTimer.deadline - performance.now()) / 1000);
    status = `剩余 ${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
  } else if (sleepTimer) {
    status = '当前曲目播完后暂停';
  }
  const button = document.getElementById('fp-sleep-timer');
  button.setAttribute('aria-pressed', String(sleepTimer !== null));
  button.setAttribute('aria-label', `睡眠定时，${status}`);
  const statusText = document.getElementById('sleep-timer-status');
  if (statusText) statusText.textContent = status;
}

function setSleepTimer(minutes) {
  clearInterval(sleepTimerTick);
  sleepTimer = minutes === null ? null : {
    minutes,
    deadline: minutes ? performance.now() + minutes * 60000 : null
  };
  if (sleepTimer?.deadline) sleepTimerTick = setInterval(updateSleepTimer, 1000);
  updateSleepTimer();
}

function openSleepTimerDialog() {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="sleep-timer-title" onkeydown="if(event.key === 'Escape') closeDialog()">
      <h3 id="sleep-timer-title" class="settings-dialog-title">睡眠定时</h3>
      <p id="sleep-timer-status" class="settings-caption"></p>
      <div class="search-source-grid sleep-timer-options" role="group" aria-label="定时选项">
        ${sleepTimerOptions.map(([minutes, label]) => {
          const selected = sleepTimer?.minutes === minutes;
          return `
            <button class="search-source-option ${selected ? 'active' : ''}" aria-pressed="${selected}"
              onclick="setSleepTimer(${minutes});openSleepTimerDialog()">
              <span>${label}</span>
              ${selected ? `<span class="search-source-check" aria-hidden="true">${ICONS.check}</span>` : ''}
            </button>`;
        }).join('')}
      </div>
      <div class="settings-dialog-actions">
        ${sleepTimer ? '<button class="settings-dialog-action" onclick="setSleepTimer(null);openSleepTimerDialog()">取消定时</button>' : ''}
        <button class="settings-dialog-action" onclick="closeDialog()">完成</button>
      </div>
    </div>`;
  document.getElementById('dialog-scrim').classList.add('active');
  updateSleepTimer();
  (card.querySelector('[aria-pressed="true"]') || card.querySelector('button')).focus();
}

const qualities = [
  { k: '24bit', badge: '24bit', highlight: true, label: 'Hi-Res 24bit', desc: '母带级高解析音频，细节最丰富' },
  { k: 'FLAC', badge: 'SQ', highlight: true, label: '无损 FLAC', desc: 'CD 级无损音质（推荐）' },
  { k: '320k', badge: 'HQ', highlight: false, label: '高品 320k', desc: '高清流畅听感，兼顾流量' },
  { k: '128k', badge: '128k', highlight: false, label: '标准 128k', desc: '极速加载，最省流量' }
];

const SPEED_OPTIONS = [
  { v: 0.5, label: '0.5x', desc: '慢速练歌 / 扒谱' },
  { v: 0.75, label: '0.75x', desc: '舒缓节奏' },
  { v: 1.0, label: '1.0x', desc: '正常语速（默认）' },
  { v: 1.25, label: '1.25x', desc: '轻快收听' },
  { v: 1.5, label: '1.5x', desc: '高效听播客/长音频' },
  { v: 2.0, label: '2.0x', desc: '极速浏览' }
];

function openSpeedDialog() {
  document.getElementById('dialog-card').innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;margin-bottom:4px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">播放倍速</h3>
      <button class="icon-btn" style="width:28px;height:28px;" onclick="closeDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <p style="margin:0 0 12px;font-size:12px;color:var(--color-on-surface-variant);">实时调整当前播放速度，切歌时保持所选倍速</p>
    <div class="search-source-grid sleep-timer-options">
      ${SPEED_OPTIONS.map(opt => {
        const active = state.playbackSpeed === opt.v;
        return `
          <button class="search-source-option ${active ? 'selected' : ''}" onclick="setPlaybackSpeed(${opt.v})">
            <div style="flex:1;min-width:0;">
              <div style="font-size:14px;font-weight:700;">${opt.label}</div>
              <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">${opt.desc}</div>
            </div>
            ${active ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
          </button>
        `;
      }).join('')}
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

function setPlaybackSpeed(speed) {
  state.playbackSpeed = speed;
  closeDialog();
  renderMiniAndFullPlayer();
  showProtoToast(`已切换至 ${speed}x 倍速`);
}

function toggleTrackFav(id) {
  const t = findTrackById(id);
  if (!t) return;
  const idx = state.favoriteIds.indexOf(id);
  if (idx >= 0) {
    state.favoriteIds.splice(idx, 1);
    showProtoToast(`已移出收藏`);
  } else {
    state.favoriteIds.push(id);
    showProtoToast(`已收藏「${t.name}」`);
  }
  renderAll();
}

let playbackErrorTimer;

function setPlaybackError(message) {
  clearTimeout(playbackErrorTimer);
  if (!message && !state.playbackError) return;

  const repeated = Boolean(message && message === state.playbackError);
  state.playbackError = message;
  renderPlaybackNotice(repeated);
  if (message) playbackErrorTimer = setTimeout(() => setPlaybackError(null), 4000);
}

function renderPlaybackNotice(repeated = false) {
  const message = state.playbackError || '';
  const shake = repeated && matchMedia('(prefers-reduced-motion: no-preference)').matches;
  document.getElementById('phone').classList.toggle('has-playback-error', Boolean(message));
  document.querySelectorAll('.playback-notice').forEach(notice => {
    if (!notice.firstElementChild) {
      notice.innerHTML = `<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M12 7.5v5m0 3.5h.01"/></svg><span></span>`;
    }
    notice.hidden = !message;
    if (notice.lastElementChild.textContent !== message) notice.lastElementChild.textContent = message;
    if (shake || !message) {
      notice.getAnimations().find(animation => animation.id === 'playback-notice-shake')?.cancel();
    }
    if (shake) {
      const animation = notice.animate(
        [0, -3, 3, 0, -2, 2, 0].map(offset => ({ transform: `translateX(${offset}px)` })),
        { duration: 300, easing: 'ease-in-out' }
      );
      animation.id = 'playback-notice-shake';
    }
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

/* 执行播放前检查音源：本地曲目跳过音源检查；未导入时弹出引导弹窗，已导入但初始化失败时保留错误条。 */
function guardPlayback(track = findTrackById(state.currentTrackId)) {
  if (track && (track.isLocal || track.platform === '本地')) {
    if (track.missingDemo && state.localMusic?.includeMissingDemo) {
      showProtoToast('本地文件已移动或删除，无法播放');
      return false;
    }
    setPlaybackError(null);
    return true;
  }
  if (state.sourceLoading) return false;
  if (state.sourceImported && !state.sourceInitFailed) {
    setPlaybackError(null);
    return true;
  }
  if (!state.sourceImported) {
    setPlaybackError(null);
    openSourceGuideDialog();
    return false;
  }

  setPlaybackError('音源初始化失败，请检查脚本后重试。');
  if (state.isPlaying) {
    state.isPlaying = false;
    renderMiniAndFullPlayer();
  }
  return false;
}

function playCollection(ids) {
  const tracks = ids.map(findTrackById);
  if (tracks.length) playTrack(tracks[0].id, tracks);
}

function playTrack(id, queue) {
  const target = findTrackById(id);
  if (!target) return;
  if (!guardPlayback(target)) return;
  if (queue) state.queue = queue;
  if (id !== state.currentTrackId) {
    if (state.lyricStatus === 'empty') state.lyricStatus = 'normal';
    state.weakDowngradedTrackId = null;
    state.weakHintDismissedTrackId = null;
  }
  state.currentTrackId = id;
  state.isPlaying = true;
  state.playbackMs = 0;
  clearPinnedLyric();
  state.historyIds = [id, ...state.historyIds.filter(x => x !== id)];
  renderAll();
}

function togglePlay() {
  if (!state.isPlaying && !guardPlayback()) return;
  state.isPlaying = !state.isPlaying;
  renderMiniAndFullPlayer();
}

function stepTrack(direction) {
  const tracks = state.queue.length ? state.queue : TRACKS;
  const index = tracks.findIndex(track => track.id === state.currentTrackId);
  const start = direction > 0 ? 0 : tracks.length - 1;
  const target = index < 0 ? start : (index + direction + tracks.length) % tracks.length;
  playTrack(tracks[target].id);
}

function nextTrack() { stepTrack(1); }
function prevTrack() { stepTrack(-1); }

function triggerFavHeartAnimation() {
  const btn = document.getElementById('fp-fav-btn');
  if (phoneFrame.dataset.playerScene === 'spring' && playerPage !== 'mini') {
    celebrate(playerPage === 'lyrics' ? document.getElementById('fp-lyrics-fav-btn') : btn);
  }
  if (btn && playerPage === 'cover') {
    btn.classList.remove('fav-pop');
    void btn.offsetWidth;
    btn.classList.add('fav-pop');
    const ghost = document.createElement('span');
    ghost.className = 'fav-ghost-heart';
    ghost.setAttribute('aria-hidden', 'true');
    ghost.innerHTML = '<svg width="23" height="23" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M19.5 12.572l-7.5 7.428-7.5-7.428A5 5 0 1 1 12 6.006a5 5 0 1 1 7.5 6.572z"/></svg>';
    btn.appendChild(ghost);
    setTimeout(() => { ghost.remove(); }, 580);
  }
  const lyricsBtn = document.getElementById('fp-lyrics-fav-btn');
  if (lyricsBtn && playerPage === 'lyrics') {
    lyricsBtn.classList.remove('fav-pop');
    void lyricsBtn.offsetWidth;
    lyricsBtn.classList.add('fav-pop');
  }
}

function toggleFav() {
  const def = state.favoriteCategories.find(c => c.isDefault) || state.favoriteCategories[0];
  if (!def) return;
  const idx = def.trackIds.indexOf(state.currentTrackId);
  const adding = idx < 0;
  if (idx >= 0) def.trackIds.splice(idx, 1);
  else def.trackIds.push(state.currentTrackId);
  syncFavoriteIdsFromCategories();
  renderAll();
  if (adding) triggerFavHeartAnimation();
}

function bindFullPlayerFavoriteButton(button) {
  if (!button) return;
  const LONG_PRESS_MS = 450;
  const MOVE_TOLERANCE_PX = 10;
  let timer = null;
  let pointerId = null;
  let startX = 0;
  let startY = 0;
  let longPressTriggered = false;

  const clearPressTimer = () => {
    if (timer !== null) {
      clearTimeout(timer);
      timer = null;
    }
    pointerId = null;
  };

  button.addEventListener('pointerdown', (event) => {
    if (!event.isPrimary || event.button !== 0) return;
    clearPressTimer();
    longPressTriggered = false;
    pointerId = event.pointerId;
    startX = event.clientX;
    startY = event.clientY;
    timer = setTimeout(() => {
      longPressTriggered = true;
      clearPressTimer();
      globalThis.openFavoriteCategoryPicker?.(state.currentTrackId);
    }, LONG_PRESS_MS);
  });

  button.addEventListener('pointermove', (event) => {
    if (timer === null || event.pointerId !== pointerId) return;
    if (Math.hypot(event.clientX - startX, event.clientY - startY) > MOVE_TOLERANCE_PX) {
      clearPressTimer();
    }
  });

  const handlePointerEnd = (event) => {
    if (pointerId === null || event.pointerId === pointerId) {
      clearPressTimer();
    }
  };
  button.addEventListener('pointerup', handlePointerEnd);
  button.addEventListener('pointercancel', handlePointerEnd);
  button.addEventListener('pointerleave', handlePointerEnd);

  button.addEventListener('contextmenu', (event) => {
    event.preventDefault();
  });

  button.addEventListener('click', (event) => {
    if (longPressTriggered) {
      longPressTriggered = false;
      event.preventDefault();
      return;
    }
    toggleFav();
  });
}

bindFullPlayerFavoriteButton(document.getElementById('fp-fav-btn'));
bindFullPlayerFavoriteButton(document.getElementById('fp-lyrics-fav-btn'));

function cyclePlayMode() { alert('原型提示：切换顺序播放 / 列表循环 / 单曲循环 / 随机播放'); }

function activateSource(id) {
  SOURCES.forEach(s => { s.active = (s.id === id); });
  sourceRuntimeReports.set(id, sampleSourceRuntime('ok'));
  state.sourceLoading = false;
  state.sourceInitFailed = false;
  renderAll();
}

function getSleepTimer() { return sleepTimer; }

registerGlobals({
  shared,
  reduceMotion,
  zero,
  qualities,
  getPlayerPage,
  renderMiniAndFullPlayer,
  smooth,
  layoutPlayer,
  place,
  drawRecord,
  drawLabels,
  drawControls,
  drawPlayer,
  samplePath,
  setPlayerTarget,
  settlePlayer,
  showPlayer,
  tickPlayer,
  openFullPlayer,
  closeFullPlayer,
  toggleLyricsView,
  clearDrag,
  releaseDrag,
  finishPlayerInteraction,
  openPlayerMoreSheet,
  closePlayerMoreSheet,
  updateSleepTimer,
  setSleepTimer,
  openSleepTimerDialog,
  openSpeedDialog,
  setPlaybackSpeed,
  toggleTrackFav,
  setPlaybackError,
  renderPlaybackNotice,
  guardPlayback,
  playCollection,
  playTrack,
  togglePlay,
  stepTrack,
  nextTrack,
  prevTrack,
  triggerFavHeartAnimation,
  toggleFav,
  cyclePlayMode,
  activateSource,
  getSleepTimer,
});

export * from './queue-sheet.js';
export * from './switch-source-dialog.js';
export * from './network-banner.js';
export * from './cover-effects.js';

export {
  shared,
  reduceMotion,
  zero,
  qualities,
  getPlayerPage,
  renderMiniAndFullPlayer,
  smooth,
  layoutPlayer,
  place,
  drawRecord,
  drawLabels,
  drawControls,
  drawPlayer,
  samplePath,
  setPlayerTarget,
  settlePlayer,
  showPlayer,
  tickPlayer,
  openFullPlayer,
  closeFullPlayer,
  toggleLyricsView,
  clearDrag,
  releaseDrag,
  finishPlayerInteraction,
  openPlayerMoreSheet,
  closePlayerMoreSheet,
  updateSleepTimer,
  setSleepTimer,
  openSleepTimerDialog,
  openSpeedDialog,
  setPlaybackSpeed,
  toggleTrackFav,
  setPlaybackError,
  renderPlaybackNotice,
  guardPlayback,
  playCollection,
  playTrack,
  togglePlay,
  stepTrack,
  nextTrack,
  prevTrack,
  triggerFavHeartAnimation,
  toggleFav,
  cyclePlayMode,
  activateSource,
  getSleepTimer,
};
