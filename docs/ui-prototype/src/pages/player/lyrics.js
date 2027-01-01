import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { LYRICS, LYRIC_TIMES, LYRIC_TRANSLATIONS, TRACK_DURATION_MS } from '../../state/mock/lyrics.js';
import { TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

const LYRIC_OFFSET_STORAGE_KEY = 'xmusic-prototype-lyric-offsets';
const LYRIC_OFFSET_STEP_MS = 500;
const LYRIC_OFFSET_LIMIT_MS = 10000;
let lyricOffsets = readLyricOffsets();

function readLyricOffsets() {
  try {
    const raw = JSON.parse(localStorage.getItem(LYRIC_OFFSET_STORAGE_KEY) || '{}');
    const result = {};
    Object.entries(raw || {}).forEach(([key, value]) => {
      if (typeof value !== 'number' || !Number.isFinite(value)) return;
      if (value % LYRIC_OFFSET_STEP_MS !== 0) return;
      if (value < -LYRIC_OFFSET_LIMIT_MS || value > LYRIC_OFFSET_LIMIT_MS) return;
      if (value === 0) return;
      result[key] = value;
    });
    return result;
  } catch {
    return {};
  }
}

function saveLyricOffsets() {
  try {
    localStorage.setItem(LYRIC_OFFSET_STORAGE_KEY, JSON.stringify(lyricOffsets));
  } catch {}
}

/* ============================================================
   P2-03 歌词偏移：数据、换算、图标入口与 Popup 浮层
   ============================================================ */
let lastHighlightedLyricIndex = null;
let lastPreviewLyricIndex = null;
let lyricScrollRafId = null;
let desktopLyricPreviewTimer = null;
let playbackTicker = null;
let lastPlaybackTick = 0;
let lyricOffsetPopupOpen = false;
/* 点击接管：被点的行保持高亮，直到播放位置走出 [start, end]，或调偏移 / 切歌 */
let pinnedLyricIndex = null;
let lyricPinStartMs = 0;
let lyricPinEndMs = 0;

function currentTrack() {
  return findTrackById(state.currentTrackId);
}

/* 偏移的持久化键：平台 + 曲目标识 */
function lyricOffsetKey(track = currentTrack()) {
  return `${track.platform || '未知平台'}|${track.id}`;
}

function currentLyricOffsetMs() {
  return lyricOffsets[lyricOffsetKey()] || 0;
}

function formatLyricOffset(ms, spaced = false) {
  if (ms === 0) return spaced ? '0.0 s' : '0.0s';
  return `${ms > 0 ? '+' : '−'}${(Math.abs(ms) / 1000).toFixed(1)}${spaced ? ' s' : 's'}`;
}

function formatLyricClock(ms) {
  const total = Math.max(0, Math.round(ms));
  const minutes = Math.floor(total / 60000);
  const seconds = Math.floor((total % 60000) / 1000);
  const tenths = Math.floor((total % 1000) / 100);
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}.${tenths}`;
}

function clampMs(value) {
  return Math.max(0, Math.min(TRACK_DURATION_MS, value));
}

/* 显示定位：播放进度减去偏移，得到用于查找歌词的时间轴位置 */
function lyricIndexAt(playbackMs) {
  const lookup = playbackMs - currentLyricOffsetMs();
  let index = -1;
  LYRIC_TIMES.forEach((time, i) => { if (time <= lookup) index = i; });
  return index;
}

/* 当前高亮行：点击接管仍在区间内时保持被点的行，否则按播放位置推导 */
function activeLyricIndexAt(playbackMs) {
  if (pinnedLyricIndex !== null) {
    if (playbackMs >= lyricPinStartMs && playbackMs <= lyricPinEndMs) return pinnedLyricIndex;
    pinnedLyricIndex = null;
  }
  return lyricIndexAt(playbackMs);
}

function retryLyricLoad() {
  state.lyricStatus = 'loading';
  renderLyricLines();
  setTimeout(() => {
    state.lyricStatus = 'normal';
    renderLyricLines();
  }, 420);
}

function renderLyricLines() {
  const container = document.getElementById('lyrics-scroll');
  if (!container) return;
  if (state.lyricStatus === 'empty') {
    container.innerHTML = `<div class="state-box" role="status">
      <div class="state-icon" aria-hidden="true">${lineIcon('M4 6h16M4 12h16M4 18h10', 26)}</div>
      <p class="state-title">暂无歌词</p></div>`;
    renderLyricPreview(-1);
    return;
  }
  if (state.lyricStatus === 'loading') {
    container.innerHTML = '<div class="import-progress" role="status">正在加载歌词…</div>';
    return;
  }
  if (state.lyricStatus === 'error') {
    container.innerHTML = `<div class="state-box" style="margin:auto 0;text-align:center;" role="alert">
      <div class="state-icon error" aria-hidden="true">${ICONS.warningTriangle(24)}</div>
      <p class="state-title">歌词加载失败</p>
      <p class="state-desc">网络请求超时，请检查网络连接后重试。</p>
      <button type="button" class="btn-tonal-pill" style="margin-top:14px;" onclick="retryLyricLoad()">重试</button>
    </div>`;
    return;
  }
  const index = activeLyricIndexAt(state.playbackMs);
  container.dataset.lyricSize = state.lyricFontSize;
  container.innerHTML = LYRICS.map((line, i) => `
    <div class="lyric-line ${i % 2 === 0 ? 'word-timed' : ''} ${i === index ? 'active' : ''}" data-lyric-index="${i}"
      onclick="seekToLyricLine(${i})">
      <div>${line}</div>
      ${state.showLyricTranslation && LYRIC_TRANSLATIONS[i] ? `<div class="lyric-trans">${LYRIC_TRANSLATIONS[i]}</div>` : ''}
    </div>
  `).join('');
  lastHighlightedLyricIndex = index;
  renderLyricPreview(index);
  scrollActiveLyricIntoView(index);
}

function renderLyricPreview(index) {
  const current = document.getElementById('fp-lyric-curr');
  const next = document.getElementById('fp-lyric-next');
  if (!current) return;
  if (state.lyricStatus === 'empty') {
    lastPreviewLyricIndex = null;
    current.textContent = '暂无歌词，点击查看';
    next.textContent = '';
    return;
  }
  const changed = lastPreviewLyricIndex !== null && index !== lastPreviewLyricIndex;
  lastPreviewLyricIndex = index;
  current.textContent = index >= 0 ? LYRICS[index] : '♪ 前奏';
  next.textContent = index + 1 < LYRICS.length ? LYRICS[index + 1] : '';
  if (changed) {
    [current, next].forEach(el => {
      if (!el) return;
      el.classList.remove('switching');
      void el.offsetWidth;
      el.classList.add('switching');
    });
  }
}

function scrollActiveLyricIntoView(index, instant = false) {
  const stage = document.getElementById('fp-lyrics-stage');
  const container = document.getElementById('lyrics-scroll');
  if (!stage || !container || !stage.classList.contains('active') || index < 0) return;
  const line = container.querySelector(`.lyric-line[data-lyric-index="${index}"]`);
  if (!line) return;
  const targetTop = Math.max(0, line.offsetTop - container.clientHeight * 0.42 + line.offsetHeight / 2);
  if (lyricScrollRafId != null) {
    cancelAnimationFrame(lyricScrollRafId);
    lyricScrollRafId = null;
  }
  const reduceMotion = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  if (instant || reduceMotion) {
    container.scrollTop = targetTop;
    return;
  }
  const startTop = container.scrollTop;
  const delta = targetTop - startTop;
  if (Math.abs(delta) < 1) {
    container.scrollTop = targetTop;
    return;
  }
  const durationMs = 420;
  const startTime = performance.now();
  const step = now => {
    const t = Math.min(1, (now - startTime) / durationMs);
    const eased = 1 - Math.pow(1 - t, 3);
    container.scrollTop = startTop + delta * eased;
    if (t < 1) {
      lyricScrollRafId = requestAnimationFrame(step);
    } else {
      lyricScrollRafId = null;
    }
  };
  lyricScrollRafId = requestAnimationFrame(step);
}

function updateLyricHighlight(index) {
  const container = document.getElementById('lyrics-scroll');
  if (!container) return;
  const changed = index !== lastHighlightedLyricIndex;
  container.querySelectorAll('.lyric-line').forEach(line => {
    const isActive = Number(line.dataset.lyricIndex) === index;
    line.classList.toggle('active', isActive);
    if (changed) line.classList.remove('line-entering');
  });
  if (changed) {
    lastHighlightedLyricIndex = index;
    if (index >= 0) {
      const activeLine = container.querySelector(`.lyric-line[data-lyric-index="${index}"]`);
      if (activeLine) {
        void activeLine.offsetWidth;
        activeLine.classList.add('line-entering');
      }
    }
    scrollActiveLyricIntoView(index);
  }
}

/* 点击歌词：跳转位置 = 该行时间戳 + 偏移（钳到 0 以上），并让该行接管高亮直到下一行 */
function seekToLyricLine(index) {
  const startMs = Math.max(0, LYRIC_TIMES[index] + currentLyricOffsetMs());
  const spanMs = index + 1 < LYRIC_TIMES.length ? LYRIC_TIMES[index + 1] - LYRIC_TIMES[index] : null;
  pinnedLyricIndex = index;
  lyricPinStartMs = startMs;
  lyricPinEndMs = spanMs === null ? Number.MAX_SAFE_INTEGER : startMs + Math.max(0, spanMs);
  state.playbackMs = clampMs(startMs);
  updatePlaybackUi();
}

const seekBar = document.getElementById('dock-seek');
seekBar.max = TRACK_DURATION_MS;
const elapsed = document.getElementById('dock-elapsed');
const durationLabel = formatLyricClock(TRACK_DURATION_MS).slice(0, 5);
document.getElementById('dock-duration').textContent = durationLabel;
seekBar.addEventListener('input', () => {
  clearPinnedLyric();
  state.playbackMs = clampMs(seekBar.valueAsNumber);
  updatePlaybackUi();
});

function updatePlaybackUi() {
  const position = clampMs(state.playbackMs);
  const stamp = formatLyricClock(position).slice(0, 5);
  seekBar.value = position;
  seekBar.style.setProperty('--played', (100 * position / TRACK_DURATION_MS) + '%');
  if (elapsed.textContent !== stamp) {
    elapsed.textContent = stamp;
    seekBar.setAttribute('aria-valuetext', stamp + ' / ' + durationLabel);
  }
  document.getElementById('mini-ring-progress').style.strokeDashoffset = 89.22 * (1 - position / TRACK_DURATION_MS);
  const fill = document.getElementById('fp-progress-fill');
  if (fill) fill.style.width = `${(position / TRACK_DURATION_MS) * 100}%`;
  const currentTime = document.getElementById('fp-time-current');
  if (currentTime) currentTime.textContent = formatLyricClock(position).slice(0, 5);
  const totalTime = document.getElementById('fp-time-total');
  if (totalTime) totalTime.textContent = formatLyricClock(TRACK_DURATION_MS).slice(0, 5);

  const index = activeLyricIndexAt(position);
  updateLyricHighlight(index);
  renderLyricPreview(index);
  updateLyricOffsetDisplays();
}

function updateLyricOffsetDisplays() {
  const offset = currentLyricOffsetMs();
  const entry = document.getElementById('lyric-offset-entry');
  if (entry) {
    entry.classList.toggle('active', offset !== 0);
    entry.setAttribute('aria-label', offset === 0 ? '歌词偏移：未调整' : `歌词偏移 ${formatLyricOffset(offset, true)}`);
  }
  if (lyricOffsetPopupOpen) renderLyricOffsetPopupValues();
}

function setLyricOffset(ms) {
  const stepped = Math.round(ms / LYRIC_OFFSET_STEP_MS) * LYRIC_OFFSET_STEP_MS;
  const clamped = Math.max(-LYRIC_OFFSET_LIMIT_MS, Math.min(LYRIC_OFFSET_LIMIT_MS, stepped));
  const key = lyricOffsetKey();
  if (clamped === 0) delete lyricOffsets[key];
  else lyricOffsets[key] = clamped;
  /* 时间轴整体平移，点击接管随之结束，高亮交回按播放位置推导 */
  pinnedLyricIndex = null;
  saveLyricOffsets();
  updatePlaybackUi();
  renderLyricOffsetConsole();
}

function nudgeLyricOffset(deltaMs) {
  setLyricOffset(currentLyricOffsetMs() + deltaMs);
}

function resetLyricOffset() {
  setLyricOffset(0);
}

/* 播放进度模拟：用于演示歌词随进度高亮，以及偏移对定位与跳转的共同作用 */
function startPlaybackTicker() {
  if (playbackTicker) return;
  lastPlaybackTick = performance.now();
  playbackTicker = setInterval(() => {
    const now = performance.now();
    const delta = now - lastPlaybackTick;
    lastPlaybackTick = now;
    if (!state.isPlaying || seekBar.matches(':active')) return;
    state.playbackMs = clampMs(state.playbackMs + delta * state.playbackSpeed);
    if (state.playbackMs >= TRACK_DURATION_MS) {
      state.isPlaying = false;
      const index = state.queue.findIndex(track => track.id === state.currentTrackId);
      if (getSleepTimer()?.minutes === 0) setSleepTimer(null);
      else if (index >= 0 && index + 1 < state.queue.length) {
        playTrack(state.queue[index + 1].id);
        return;
      }
      renderMiniAndFullPlayer();
      return;
    }
    updatePlaybackUi();
  }, 200);
}

function openLyricOffsetPopup() {
  const popup = document.getElementById('lyric-offset-popup');
  const scrim = document.getElementById('lyric-offset-scrim');
  if (!popup || !scrim) return;
  popup.removeAttribute("style");
  popup.className = `lyric-offset-popup mode-${state.offsetPopupVariant}`;
  popup.innerHTML = `
    ${state.offsetPopupVariant === 'sheet' ? '<div class="sheet-handle"></div>' : ''}
    <div class="offset-popup-head">
      <div style="min-width:0;">
        <span id="lyric-offset-title" class="offset-popup-title">歌词偏移</span>
        <span id="offset-track-caption" class="offset-popup-sub"></span>
      </div>
      <button type="button" class="icon-btn offset-popup-close" onclick="closeLyricOffsetPopup()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <div class="offset-value-row">
      <button type="button" class="offset-step-lg" onclick="nudgeLyricOffset(-500)" aria-label="歌词提前 0.5 秒">−</button>
      <div class="offset-readout">
        <div id="offset-value-lg" class="offset-readout-value">0.0 s</div>
        <div id="offset-range-hint" class="offset-readout-sub">±0.5s 步进 · 范围 ±10s</div>
      </div>
      <button type="button" class="offset-step-lg" onclick="nudgeLyricOffset(500)" aria-label="歌词延后 0.5 秒">+</button>
    </div>
    <div class="offset-popup-foot">
      <span class="offset-popup-tip">正值 = 歌词延后</span>
      <button id="offset-reset-btn" type="button" class="offset-reset-btn" onclick="resetLyricOffset()">归零</button>
    </div>`;
  scrim.className = `scrim active${state.offsetPopupVariant === 'popover' ? ' popover-mode' : ''}`;
  lyricOffsetPopupOpen = true;
  renderLyricOffsetPopupValues();
  if (state.offsetPopupVariant === 'popover') positionLyricPopover('offset');
  const entry = document.getElementById('lyric-offset-entry');
  if (entry) entry.setAttribute('aria-expanded', 'true');
  popup.querySelector('button')?.focus();
}

function closeLyricOffsetPopup() {
  if (!lyricOffsetPopupOpen) return;
  const scrim = document.getElementById('lyric-offset-scrim');
  // 只移除 active，保留 popover-mode：贴边卡片形态的遮罩本身是透明的，
  // 若在此处还原 .scrim 基础样式，关闭瞬间会立刻铺上深色背景 + 模糊再淡出，表现为背景闪一下。
  if (scrim) scrim.classList.remove('active');
  lyricOffsetPopupOpen = false;
  const entry = document.getElementById('lyric-offset-entry');
  if (entry) {
    entry.setAttribute('aria-expanded', 'false');
    entry.focus();
  }
}

function toggleLyricOffsetPopup() {
  if (lyricOffsetPopupOpen) closeLyricOffsetPopup();
  else openLyricOffsetPopup();
}

function positionLyricPopover(kind) {
  const phone = document.getElementById('phone').getBoundingClientRect();
  const entry = document.getElementById(`lyric-${kind}-entry`).getBoundingClientRect();
  const popup = document.getElementById(`lyric-${kind}-popup`);
  const center = (entry.left + entry.right) / 2 - phone.left;
  const left = Math.max(14, Math.min(center - popup.offsetWidth + 24, phone.width - popup.offsetWidth - 14));
  popup.style.top = `${entry.bottom - phone.top + 9}px`;
  popup.style.left = `${left}px`;
  popup.style.setProperty('--anchor-x', `${center - left}px`);
}

const alignLabels = { left: '左对齐', center: '居中', right: '右对齐' };
const lyricSizeLabels = { small: '小', normal: '标准', large: '大' };
const alignEntry = document.getElementById('lyric-align-entry');
const alignScrim = document.getElementById('lyric-align-scrim');
function alignmentIcon(value) {
  const x = { left: 3, center: 6, right: 9 }[value];
  return `<svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" aria-hidden="true"><path d="M3 5h18M${x} 10h12M3 15h18M${x} 20h12"/></svg>`;
}
function applyLyricAlignment(value) {
  const scroller = document.getElementById('lyrics-scroll');
  if (scroller) {
    scroller.style.textAlign = value;
    scroller.dataset.align = value;
  }
  alignEntry.innerHTML = alignmentIcon(value);
  alignEntry.setAttribute('aria-label', `歌词显示，当前${alignLabels[value]}`);
  alignScrim.querySelectorAll('.alignment-options button').forEach(btn => btn.setAttribute('aria-pressed', String(btn.value === value)));
}
function applyLyricFontSize(size) {
  state.lyricFontSize = size;
  const scroller = document.getElementById('lyrics-scroll');
  if (scroller) scroller.dataset.lyricSize = size;
  alignScrim.querySelectorAll('.lyric-size-options button').forEach(btn => btn.setAttribute('aria-pressed', String(btn.value === size)));
}
function toggleLyricTranslation() {
  state.showLyricTranslation = !state.showLyricTranslation;
  const sw = document.getElementById('lyric-trans-switch');
  if (sw) {
    sw.classList.toggle('on', state.showLyricTranslation);
    sw.setAttribute('aria-checked', String(state.showLyricTranslation));
  }
  renderLyricLines();
}
function toggleLyricRomaji() {
  state.showLyricRomaji = !state.showLyricRomaji;
  const sw = document.getElementById('lyric-romaji-switch');
  if (sw) {
    sw.classList.toggle('on', state.showLyricRomaji);
    sw.setAttribute('aria-checked', String(state.showLyricRomaji));
  }
  showProtoToast(state.showLyricRomaji ? '已开启音译 / 罗马音显示' : '已关闭音译 / 罗马音显示');
}
const DESKTOP_LYRIC_COLORS = ['#FF5A5F', '#4FC3F7', '#5CE08A', '#F5B73B', '#BA68C8'];
function effectiveDesktopLyricColor() {
  if (state.desktopLyricFollowCover) {
    return state.desktopLyricCoverAccent || state.desktopLyricColor;
  }
  return state.desktopLyricColor;
}
document.addEventListener('coveraccentchange', e => {
  state.desktopLyricCoverAccent = e.detail?.accent || null;
  if (state.desktopLyricFollowCover) {
    syncDesktopLyricUi();
    if (document.getElementById('dialog-scrim')?.classList.contains('active')) {
      const autoDot = document.querySelector('#dialog-scrim .desktop-color-dot.auto-cover');
      if (autoDot && state.desktopLyricCoverAccent) {
        autoDot.style.background = state.desktopLyricCoverAccent;
      }
    }
  }
});
function syncDesktopLyricUi() {
  const sw = document.getElementById('lyric-desktop-switch');
  const sub = document.getElementById('lyric-desktop-sub');
  if (sw) {
    sw.classList.toggle('on', state.desktopLyricEnabled);
    sw.setAttribute('aria-checked', String(state.desktopLyricEnabled));
  }
  if (sub) {
    sub.textContent = state.desktopLyricEnabled
      ? (state.desktopLyricLocked ? '已锁定 · 点设置页或通知栏解锁' : '已开启 · 退至后台自动显示')
      : '退至后台时悬浮显示歌词';
  }
  const box = document.getElementById('desktop-lyric-box');
  const banner = document.getElementById('desktop-lock-banner');
  const line1 = document.getElementById('desktop-lyric-line-1');
  const line2 = document.getElementById('desktop-lyric-line-2');
  const styleBtn = document.getElementById('desktop-lyric-style-btn');
  const dots = document.getElementById('desktop-color-dots');
  const incBtn = document.getElementById('desktop-size-inc');
  const decBtn = document.getElementById('desktop-size-dec');
  const playIcon = document.getElementById('desktop-lyric-play-icon');
  if (box) {
    box.style.top = `${(state.desktopLyricYFraction * 100).toFixed(2)}%`;
    box.classList.toggle('panel-open', state.desktopLyricPanelOpen && !state.desktopLyricLocked);
    box.classList.toggle('style-open', state.desktopLyricStyleOpen && !state.desktopLyricLocked);
    box.classList.toggle('locked', state.desktopLyricLocked);
  }
  if (banner) banner.classList.toggle('active', state.desktopLyricLocked);
  if (line1) {
    line1.style.color = effectiveDesktopLyricColor();
    line1.style.fontSize = `${state.desktopLyricFontSize}px`;
  }
  if (line2) {
    line2.style.display = state.desktopLyricDoubleLine ? '' : 'none';
    line2.style.fontSize = `${Math.max(12, Math.round(state.desktopLyricFontSize * 0.88))}px`;
  }
  if (styleBtn) styleBtn.classList.toggle('active', state.desktopLyricStyleOpen);
  if (incBtn) incBtn.disabled = state.desktopLyricFontSize >= 28;
  if (decBtn) decBtn.disabled = state.desktopLyricFontSize <= 14;
  if (playIcon) {
    playIcon.innerHTML = state.desktopLyricPlaying
      ? '<rect x="7" y="5" width="3.2" height="14" rx="1.4"/><rect x="13.8" y="5" width="3.2" height="14" rx="1.4"/>'
      : '<path d="M8 5.5v13l11-6.5-11-6.5z"/>';
  }
  if (dots) {
    const autoStyle = state.desktopLyricCoverAccent ? `style="background:${state.desktopLyricCoverAccent}"` : '';
    const autoDot = `<button type="button" class="desktop-color-dot auto-cover ${state.desktopLyricFollowCover ? 'active' : ''}" ${autoStyle} title="跟随封面强调色" aria-label="跟随封面强调色" onclick="toggleDesktopLyricFollowCover()"></button>`;
    const presetDots = DESKTOP_LYRIC_COLORS.map(c =>
      `<button type="button" class="desktop-color-dot ${!state.desktopLyricFollowCover && state.desktopLyricColor === c ? 'active' : ''}" style="background:${c}" onclick="setDesktopLyricColor('${c}')">${!state.desktopLyricFollowCover && state.desktopLyricColor === c ? '✓' : ''}</button>`
    ).join('');
    dots.innerHTML = autoDot + presetDots;
  }
}
function toggleDesktopLyricFromPopup() {
  state.desktopLyricEnabled = !state.desktopLyricEnabled;
  if (!state.desktopLyricEnabled) state.desktopLyricLocked = false;
  syncDesktopLyricUi();
  renderSettings();
  showProtoToast(state.desktopLyricEnabled ? '已开启桌面歌词（切至桌面自动浮现）' : '已关闭桌面歌词');
}
function startDesktopLyricPreviewTimer() {
  stopDesktopLyricPreviewTimer();
  const stage = document.getElementById('desktop-lyric-stage');
  if (!stage?.classList.contains('active') || !state.desktopLyricPlaying) return;
  desktopLyricPreviewTimer = setInterval(() => {
    if (!document.getElementById('desktop-lyric-stage')?.classList.contains('active') || !state.desktopLyricPlaying) {
      stopDesktopLyricPreviewTimer();
      return;
    }
    stepDesktopLyricPreviewLine();
  }, 2400);
}
function stopDesktopLyricPreviewTimer() {
  if (desktopLyricPreviewTimer != null) {
    clearInterval(desktopLyricPreviewTimer);
    desktopLyricPreviewTimer = null;
  }
}
function openDesktopLyricStage() {
  state.desktopLyricEnabled = true;
  state.desktopLyricPanelOpen = true;
  state.desktopLyricStyleOpen = false;
  syncDesktopLyricUi();
  document.getElementById('desktop-lyric-stage')?.classList.add('active');
  startDesktopLyricPreviewTimer();
}
function closeDesktopLyricStage(openPlayer) {
  stopDesktopLyricPreviewTimer();
  document.getElementById('desktop-lyric-stage')?.classList.remove('active');
  if (openPlayer) jumpTo('player-lyrics');
}
function disableDesktopLyricFromStage() {
  stopDesktopLyricPreviewTimer();
  state.desktopLyricEnabled = false;
  state.desktopLyricLocked = false;
  state.desktopLyricPanelOpen = false;
  state.desktopLyricStyleOpen = false;
  syncDesktopLyricUi();
  renderSettings();
  document.getElementById('desktop-lyric-stage')?.classList.remove('active');
  showProtoToast('已关闭桌面歌词');
}
let desktopLyricSuppressClick = false;
function toggleDesktopLyricPanel() {
  if (state.desktopLyricLocked || desktopLyricSuppressClick) return;
  state.desktopLyricPanelOpen = !state.desktopLyricPanelOpen;
  if (!state.desktopLyricPanelOpen) state.desktopLyricStyleOpen = false;
  syncDesktopLyricUi();
}
(function initDesktopLyricDrag() {
  const box = document.getElementById('desktop-lyric-box');
  const stage = document.getElementById('desktop-lyric-stage');
  if (!box || !stage) return;
  let dragging = false;
  let moved = false;
  let pointerId = null;
  let startY = 0;
  let startTopPx = 0;
  box.addEventListener('pointerdown', e => {
    if (state.desktopLyricLocked) return;
    if (e.target.closest('button')) return;
    const stageRect = stage.getBoundingClientRect();
    if (!stageRect.height) return;
    dragging = true;
    moved = false;
    pointerId = e.pointerId;
    startY = e.clientY;
    startTopPx = state.desktopLyricYFraction * stageRect.height;
    try { box.setPointerCapture(pointerId); } catch { /* 忽略不支持指针捕获环境 */ }
  });
  box.addEventListener('pointermove', e => {
    if (!dragging || e.pointerId !== pointerId) return;
    const dy = e.clientY - startY;
    if (!moved && Math.abs(dy) >= 6) {
      moved = true;
      box.classList.add('dragging');
    }
    if (!moved) return;
    const stageRect = stage.getBoundingClientRect();
    if (!stageRect.height) return;
    const minTop = stageRect.height * 0.06;
    const maxTop = Math.max(minTop, stageRect.height - Math.max(box.offsetHeight, 120) - 24);
    const clampedTop = Math.max(minTop, Math.min(maxTop, startTopPx + dy));
    state.desktopLyricYFraction = clampedTop / stageRect.height;
    box.style.top = `${(state.desktopLyricYFraction * 100).toFixed(2)}%`;
  });
  const finishDrag = e => {
    if (!dragging || (e && e.pointerId !== pointerId)) return;
    dragging = false;
    box.classList.remove('dragging');
    if (moved) {
      desktopLyricSuppressClick = true;
      setTimeout(() => { desktopLyricSuppressClick = false; }, 120);
    }
    try { if (pointerId != null) box.releasePointerCapture(pointerId); } catch { /* 忽略 */ }
    pointerId = null;
  };
  box.addEventListener('pointerup', finishDrag);
  box.addEventListener('pointercancel', finishDrag);
})();
function toggleDesktopLyricStyleBar() {
  if (state.desktopLyricLocked) return;
  state.desktopLyricPanelOpen = true;
  state.desktopLyricStyleOpen = !state.desktopLyricStyleOpen;
  syncDesktopLyricUi();
}
function lockDesktopLyricPreview() {
  state.desktopLyricLocked = true;
  state.desktopLyricPanelOpen = false;
  state.desktopLyricStyleOpen = false;
  syncDesktopLyricUi();
  renderSettings();
  showProtoToast('桌面歌词已锁定，可在通知栏或应用内解锁');
}
function unlockDesktopLyricPreview() {
  state.desktopLyricLocked = false;
  syncDesktopLyricUi();
  renderSettings();
  showProtoToast('桌面歌词已解锁');
}
function toggleDesktopLyricPlayPreview() {
  state.desktopLyricPlaying = !state.desktopLyricPlaying;
  syncDesktopLyricUi();
  if (state.desktopLyricPlaying) {
    startDesktopLyricPreviewTimer();
  } else {
    stopDesktopLyricPreviewTimer();
  }
}
function setDesktopLyricColor(color) {
  state.desktopLyricFollowCover = false;
  state.desktopLyricColor = color;
  syncDesktopLyricUi();
  if (document.getElementById('dialog-scrim')?.classList.contains('active')) openDesktopLyricDialog();
}
function toggleDesktopLyricFollowCover() {
  state.desktopLyricFollowCover = true;
  syncDesktopLyricUi();
  if (document.getElementById('dialog-scrim')?.classList.contains('active')) openDesktopLyricDialog();
  showProtoToast(
    state.desktopLyricCoverAccent
      ? '已开启跟随封面强调色'
      : '已开启跟随封面强调色（无封面时回退预设色）'
  );
}
function toggleDesktopLyricSwitchAnimation() {
  state.desktopLyricSwitchAnimation = !state.desktopLyricSwitchAnimation;
  if (document.getElementById('dialog-scrim')?.classList.contains('active')) openDesktopLyricDialog();
}
function triggerDesktopLyricLineAnim(el) {
  if (!el || !state.desktopLyricSwitchAnimation) return;
  el.classList.remove('switching');
  void el.offsetWidth;
  el.classList.add('switching');
}
function stepDesktopLyricPreviewLine() {
  if (!LYRICS.length) return;
  state.desktopLyricPreviewIndex = (state.desktopLyricPreviewIndex + 1) % LYRICS.length;
  const idx = state.desktopLyricPreviewIndex;
  const line1 = document.getElementById('desktop-lyric-line-1');
  const line2 = document.getElementById('desktop-lyric-line-2');
  if (line1) {
    line1.textContent = LYRICS[idx];
    triggerDesktopLyricLineAnim(line1);
  }
  if (line2) {
    const trans = state.desktopLyricShowTranslation && LYRIC_TRANSLATIONS[idx]
      ? LYRIC_TRANSLATIONS[idx]
      : (LYRICS[(idx + 1) % LYRICS.length] || '');
    line2.textContent = trans;
    if (state.desktopLyricDoubleLine) triggerDesktopLyricLineAnim(line2);
  }
}
function stepDesktopLyricFontSize(delta) {
  state.desktopLyricFontSize = Math.max(14, Math.min(28, state.desktopLyricFontSize + delta));
  syncDesktopLyricUi();
  renderSettings();
  if (document.getElementById('dialog-scrim')?.classList.contains('active')) openDesktopLyricDialog();
}
function openDesktopLyricDialog() {
  showSettingsDialog('桌面歌词', `
    <div style="display:flex;flex-direction:column;gap:12px;margin:12px 0 16px;">
      <div class="lyric-toggle-row" onclick="state.desktopLyricEnabled=!state.desktopLyricEnabled;if(!state.desktopLyricEnabled)state.desktopLyricLocked=false;syncDesktopLyricUi();renderSettings();openDesktopLyricDialog();" style="cursor:pointer;">
        <div>
          <div class="lyric-display-label" style="color:var(--color-on-surface);">开启桌面歌词</div>
          <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">回到应用前台自动暂隐，切出桌面自动显示</div>
        </div>
        <div class="m3-switch ${state.desktopLyricEnabled ? 'on' : ''}"><div class="m3-switch-thumb"></div></div>
      </div>
      <div class="lyric-toggle-row" onclick="if(!state.desktopLyricEnabled)return;state.desktopLyricLocked=!state.desktopLyricLocked;syncDesktopLyricUi();renderSettings();openDesktopLyricDialog();" style="cursor:pointer;opacity:${state.desktopLyricEnabled ? 1 : 0.45};">
        <div>
          <div class="lyric-display-label" style="color:var(--color-on-surface);">锁定桌面歌词</div>
          <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">锁定后触摸完全穿透，可在通知栏或此处解锁</div>
        </div>
        <div class="m3-switch ${state.desktopLyricLocked ? 'on' : ''}"><div class="m3-switch-thumb"></div></div>
      </div>
      <div class="lyric-toggle-row" onclick="state.desktopLyricDoubleLine=!state.desktopLyricDoubleLine;syncDesktopLyricUi();renderSettings();openDesktopLyricDialog();" style="cursor:pointer;">
        <div>
          <div class="lyric-display-label" style="color:var(--color-on-surface);">双行显示</div>
          <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">关闭后仅展示当前演唱行</div>
        </div>
        <div class="m3-switch ${state.desktopLyricDoubleLine ? 'on' : ''}"><div class="m3-switch-thumb"></div></div>
      </div>
      <div class="lyric-toggle-row" onclick="state.desktopLyricShowTranslation=!state.desktopLyricShowTranslation;syncDesktopLyricUi();openDesktopLyricDialog();" style="cursor:pointer;">
        <div>
          <div class="lyric-display-label" style="color:var(--color-on-surface);">优先显示译文</div>
          <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">双行模式下第二行优先展示当前句译文</div>
        </div>
        <div class="m3-switch ${state.desktopLyricShowTranslation ? 'on' : ''}"><div class="m3-switch-thumb"></div></div>
      </div>
      <div class="lyric-toggle-row" onclick="toggleDesktopLyricSwitchAnimation()" style="cursor:pointer;">
        <div>
          <div class="lyric-display-label" style="color:var(--color-on-surface);">歌词切换动画</div>
          <div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:2px;">切行时以轻量淡入上浮过渡展示</div>
        </div>
        <div class="m3-switch ${state.desktopLyricSwitchAnimation ? 'on' : ''}"><div class="m3-switch-thumb"></div></div>
      </div>
      <div style="display:flex;align-items:center;justify-content:space-between;padding-top:4px;">
        <span class="lyric-display-label" style="color:var(--color-on-surface);">高亮配色</span>
        <div class="desktop-color-dots">
          <button type="button" class="desktop-color-dot auto-cover ${state.desktopLyricFollowCover ? 'active' : ''}" style="${state.desktopLyricCoverAccent ? `background:${state.desktopLyricCoverAccent};` : ''}border-color:${state.desktopLyricFollowCover ? 'var(--color-on-surface)' : 'transparent'}" title="跟随封面强调色" aria-label="跟随封面强调色" onclick="toggleDesktopLyricFollowCover()"></button>
          ${DESKTOP_LYRIC_COLORS.map(c => `<button type="button" class="desktop-color-dot ${!state.desktopLyricFollowCover && state.desktopLyricColor === c ? 'active' : ''}" style="background:${c};border-color:${!state.desktopLyricFollowCover && state.desktopLyricColor === c ? 'var(--color-on-surface)' : 'transparent'}" onclick="setDesktopLyricColor('${c}')">${!state.desktopLyricFollowCover && state.desktopLyricColor === c ? '✓' : ''}</button>`).join('')}
        </div>
      </div>
      ${state.desktopLyricFollowCover ? '<div style="font-size:11px;color:var(--color-on-surface-variant);margin-top:-6px;text-align:right;">当前跟随封面强调色，无封面时回退预设色</div>' : ''}
      <div style="display:flex;align-items:center;justify-content:space-between;">
        <span class="lyric-display-label" style="color:var(--color-on-surface);">字号大小 (${state.desktopLyricFontSize}sp)</span>
        <div class="desktop-size-btns">
          <button type="button" class="settings-dialog-action" onclick="stepDesktopLyricFontSize(-2)" ${state.desktopLyricFontSize <= 14 ? 'disabled' : ''}>T−</button>
          <button type="button" class="settings-dialog-action" onclick="stepDesktopLyricFontSize(2)" ${state.desktopLyricFontSize >= 28 ? 'disabled' : ''}>T+</button>
        </div>
      </div>
    </div>
    <div class="settings-dialog-actions" style="justify-content:space-between;">
      <div style="display:flex;gap:8px;">
        <button type="button" class="settings-dialog-action" onclick="closeDialog();openDesktopLyricStage()">预览悬浮窗</button>
        <button type="button" class="settings-dialog-action" onclick="state.desktopLyricYFraction=0.44;syncDesktopLyricUi();showProtoToast('已重置桌面歌词位置')">重置位置</button>
      </div>
      <button type="button" class="btn-primary-pill" style="padding:0 16px;height:38px" onclick="closeDialog()">完成</button>
    </div>
  `);
}
function openLyricAlignment() {
  positionLyricPopover('align');
  alignScrim.classList.add('active');
  alignEntry.setAttribute('aria-expanded', 'true');
  alignScrim.querySelector('.alignment-options [aria-pressed="true"]')?.focus();
}
function closeLyricAlignment() {
  alignScrim.classList.remove('active');
  alignEntry.setAttribute('aria-expanded', 'false');
  alignEntry.focus();
}
alignScrim.querySelector('.alignment-options').innerHTML = Object.entries(alignLabels).map(([key, label]) =>
  `<button value="${key}">${alignmentIcon(key)}${label}</button>`
).join('');
alignScrim.querySelectorAll('.alignment-options button').forEach(btn => btn.onclick = () => {
  applyLyricAlignment(btn.value);
  try { localStorage.setItem('xmusic.lyricAlignment', btn.value); } catch { /* 仅本次生效 */ }
});
alignScrim.querySelector('.lyric-size-options').innerHTML = Object.entries(lyricSizeLabels).map(([key, label]) =>
  `<button value="${key}">${label}</button>`
).join('');
alignScrim.querySelectorAll('.lyric-size-options button').forEach(btn => btn.onclick = () => {
  applyLyricFontSize(btn.value);
});
let savedAlignment;
try { savedAlignment = localStorage.getItem('xmusic.lyricAlignment'); } catch { /* 使用默认值 */ }
applyLyricAlignment(Object.keys(alignLabels).includes(savedAlignment) ? savedAlignment : 'left');
applyLyricFontSize(state.lyricFontSize);

function renderLyricOffsetPopupValues() {
  if (!lyricOffsetPopupOpen) return;
  const offset = currentLyricOffsetMs();
  const track = currentTrack();

  const caption = document.getElementById('offset-track-caption');
  if (caption) caption.textContent = `${track.platform} · ${track.name}`;

  const value = document.getElementById('offset-value-lg');
  if (value) {
    value.textContent = formatLyricOffset(offset, true);
    value.classList.toggle('active', offset !== 0);
  }
  const stepButtons = document.querySelectorAll('#lyric-offset-popup .offset-step-lg');
  if (stepButtons[0]) {
    stepButtons[0].disabled = offset <= -LYRIC_OFFSET_LIMIT_MS;
    stepButtons[0].setAttribute('aria-label', '歌词提前 0.5 秒');
  }
  if (stepButtons[1]) stepButtons[1].disabled = offset >= LYRIC_OFFSET_LIMIT_MS;
  const rangeHint = document.getElementById('offset-range-hint');
  if (rangeHint) rangeHint.textContent = '±0.5s 步进 · 范围 ±10s';
  const reset = document.getElementById('offset-reset-btn');
  if (reset) reset.disabled = offset === 0;
}

function setLyricOffsetVariant(variant) {
  state.offsetPopupVariant = variant;
  applyLyricOffsetVariant();
  if (lyricOffsetPopupOpen) openLyricOffsetPopup();
}

function applyLyricOffsetVariant() {
  document.querySelectorAll('[data-ctrl="offset-variant"]').forEach(btn => {
    btn.classList.toggle('active', btn.dataset.val === state.offsetPopupVariant);
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

function renderLyricOffsetConsole(message = '') {
  const el = document.getElementById('lyric-offset-store-status');
  if (!el) return;
  const entries = Object.entries(lyricOffsets);
  const detail = entries.map(([key, ms]) => {
    const [platform, trackId] = key.split('|');
    const track = TRACKS.find(item => item.id === trackId);
    return `${platform}·${track ? track.name : trackId} ${formatLyricOffset(ms)}`;
  }).join('；');
  if (message) {
    el.textContent = entries.length ? `${message}（${entries.length} 条：${detail}）` : message;
  } else {
    el.textContent = entries.length ? `已保存 ${entries.length} 条：${detail}` : '本机暂无偏移记录';
  }
}

function simulateLyricOffsetRestart() {
  state.isPlaying = false;
  closeLyricOffsetPopup();
  lyricOffsets = readLyricOffsets();
  state.playbackMs = 0;
  renderAll();
  renderLyricOffsetConsole(`已模拟冷启动，从本地存储读回 ${Object.keys(lyricOffsets).length} 条偏移`);
}

function clearAllLyricOffsets() {
  lyricOffsets = {};
  saveLyricOffsets();
  updatePlaybackUi();
  renderLyricOffsetConsole('已清除全部本机偏移记录');
}

function openLyricOffsetDemo() {
  closeQueueSheet();
  openFullPlayer(true, true);
  setTimeout(() => openLyricOffsetPopup(), 260);
}

function resetLastHighlightedLyric() { lastHighlightedLyricIndex = null; }
function clearPinnedLyric() { pinnedLyricIndex = null; }

registerGlobals({
  alignScrim,
  readLyricOffsets,
  saveLyricOffsets,
  currentTrack,
  lyricOffsetKey,
  currentLyricOffsetMs,
  formatLyricOffset,
  formatLyricClock,
  clampMs,
  lyricIndexAt,
  activeLyricIndexAt,
  retryLyricLoad,
  renderLyricLines,
  renderLyricPreview,
  scrollActiveLyricIntoView,
  updateLyricHighlight,
  seekToLyricLine,
  updatePlaybackUi,
  updateLyricOffsetDisplays,
  setLyricOffset,
  nudgeLyricOffset,
  resetLyricOffset,
  startPlaybackTicker,
  openLyricOffsetPopup,
  closeLyricOffsetPopup,
  toggleLyricOffsetPopup,
  positionLyricPopover,
  alignmentIcon,
  applyLyricAlignment,
  applyLyricFontSize,
  toggleLyricTranslation,
  toggleLyricRomaji,
  syncDesktopLyricUi,
  toggleDesktopLyricFromPopup,
  openDesktopLyricStage,
  closeDesktopLyricStage,
  disableDesktopLyricFromStage,
  toggleDesktopLyricPanel,
  toggleDesktopLyricStyleBar,
  lockDesktopLyricPreview,
  unlockDesktopLyricPreview,
  toggleDesktopLyricPlayPreview,
  effectiveDesktopLyricColor,
  setDesktopLyricColor,
  toggleDesktopLyricFollowCover,
  toggleDesktopLyricSwitchAnimation,
  stepDesktopLyricPreviewLine,
  stepDesktopLyricFontSize,
  openDesktopLyricDialog,
  openLyricAlignment,
  closeLyricAlignment,
  renderLyricOffsetPopupValues,
  setLyricOffsetVariant,
  applyLyricOffsetVariant,
  renderLyricOffsetConsole,
  simulateLyricOffsetRestart,
  clearAllLyricOffsets,
  openLyricOffsetDemo,
  resetLastHighlightedLyric,
  clearPinnedLyric,
});

export {
  alignScrim,
  readLyricOffsets,
  saveLyricOffsets,
  currentTrack,
  lyricOffsetKey,
  currentLyricOffsetMs,
  formatLyricOffset,
  formatLyricClock,
  clampMs,
  lyricIndexAt,
  activeLyricIndexAt,
  retryLyricLoad,
  renderLyricLines,
  renderLyricPreview,
  scrollActiveLyricIntoView,
  updateLyricHighlight,
  seekToLyricLine,
  updatePlaybackUi,
  updateLyricOffsetDisplays,
  setLyricOffset,
  nudgeLyricOffset,
  resetLyricOffset,
  startPlaybackTicker,
  openLyricOffsetPopup,
  closeLyricOffsetPopup,
  toggleLyricOffsetPopup,
  positionLyricPopover,
  alignmentIcon,
  applyLyricAlignment,
  applyLyricFontSize,
  toggleLyricTranslation,
  toggleLyricRomaji,
  syncDesktopLyricUi,
  toggleDesktopLyricFromPopup,
  openDesktopLyricStage,
  closeDesktopLyricStage,
  disableDesktopLyricFromStage,
  toggleDesktopLyricPanel,
  toggleDesktopLyricStyleBar,
  lockDesktopLyricPreview,
  unlockDesktopLyricPreview,
  toggleDesktopLyricPlayPreview,
  effectiveDesktopLyricColor,
  setDesktopLyricColor,
  toggleDesktopLyricFollowCover,
  toggleDesktopLyricSwitchAnimation,
  stepDesktopLyricPreviewLine,
  stepDesktopLyricFontSize,
  openDesktopLyricDialog,
  openLyricAlignment,
  closeLyricAlignment,
  renderLyricOffsetPopupValues,
  setLyricOffsetVariant,
  applyLyricOffsetVariant,
  renderLyricOffsetConsole,
  simulateLyricOffsetRestart,
  clearAllLyricOffsets,
  openLyricOffsetDemo,
  resetLastHighlightedLyric,
  clearPinnedLyric,
};
