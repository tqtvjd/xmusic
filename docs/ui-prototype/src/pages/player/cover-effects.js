import { registerGlobals } from '../../core/registry.js';
import { state } from '../../state/store.js';
import { drawPulse, drawLanternLight } from './festival-effects.js';

const playerHost = document.getElementById('phone');
const limitedMotion = matchMedia('(prefers-reduced-motion: reduce)');
const isSpring = () => playerHost.dataset.playerScene === 'spring';

function syncCoverEffectsButton() {
  const btn = document.getElementById('fp-effects-btn');
  if (!btn) return;
  const ce = state.coverEffects;
  const active = Boolean(ce.ambient || ce.ring);
  btn.classList.toggle('active', active);
  btn.setAttribute('aria-pressed', String(active));
  btn.setAttribute('aria-expanded', String(Boolean(state.coverEffectsPopoverOpen)));
  renderCoverEffectsPopover();
  ensureWaveMotionLoop();
}

function renderCoverEffectsPopover() {
  const pop = document.getElementById('fp-effects-popover');
  if (!pop) return;
  pop.classList.toggle('open', Boolean(state.coverEffectsPopoverOpen));
  if (!state.coverEffectsPopoverOpen) return;
  const ce = state.coverEffects;
  const phone = document.getElementById('phone');
  const btn = document.getElementById('fp-effects-btn');
  if (phone && btn) {
    const phoneRect = phone.getBoundingClientRect();
    const btnRect = btn.getBoundingClientRect();
    const popW = 232;
    const btnCenterX = btnRect.left - phoneRect.left + btnRect.width / 2;
    const left = Math.max(12, Math.min(phoneRect.width - popW - 12, btnCenterX - 56));
    const bottom = Math.max(12, phoneRect.bottom - btnRect.top + 10);
    pop.style.left = `${left}px`;
    pop.style.bottom = `${bottom}px`;
    pop.style.setProperty('--ep-arrow-x', `${Math.max(20, Math.min(popW - 20, btnCenterX - left))}px`);
  }
  pop.innerHTML = `
    <div class="fp-ep-head">
      <span class="fp-ep-title">封面动效</span>
      <span class="fp-ep-sub">可多选</span>
      <button type="button" class="fp-ep-close" aria-label="关闭动效选择" onclick="closeCoverEffectsPopover()">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><path d="M6 6l12 12M18 6L6 18"/></svg>
      </button>
    </div>
    <label class="fp-ep-row">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
        <circle cx="12" cy="12" r="7"/>
        <path d="M12 2Q16 5 19 5Q19 9 22 12Q19 15 19 19Q15 19 12 22Q9 19 5 19Q5 15 2 12Q5 9 5 5Q9 5 12 2Z"/>
      </svg>
      <span>双线交织</span>
      <input type="checkbox" ${ce.ring ? 'checked' : ''} onchange="toggleCoverEffect('ring')" />
    </label>
    <label class="fp-ep-row">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" aria-hidden="true">
        <path d="M2 10q5-8 10 0t10 0M2 16q5-8 10 0t10 0"/>
      </svg>
      <span>${isSpring() ? '暖光与金色律动' : '氛围背景音波'}</span>
      <input type="checkbox" ${ce.ambient ? 'checked' : ''} onchange="toggleCoverEffect('ambient')" />
    </label>
    <div class="fp-ep-divider"></div>
    <label class="fp-ep-row palette ${ce.ring ? '' : 'disabled'}">
      <span class="fp-ep-palette-dot" aria-hidden="true"></span>
      <span>双线彩色渐变</span>
      <input type="checkbox" ${ce.colorful ? 'checked' : ''} ${ce.ring ? '' : 'disabled'} onchange="toggleCoverEffect('colorful')" />
    </label>
  `;
}

function toggleCoverEffectsPopover(event) {
  if (event) event.stopPropagation();
  state.coverEffectsPopoverOpen = !state.coverEffectsPopoverOpen;
  syncCoverEffectsButton();
}

function closeCoverEffectsPopover() {
  if (!state.coverEffectsPopoverOpen) return;
  state.coverEffectsPopoverOpen = false;
  syncCoverEffectsButton();
}

function toggleCoverEffect(key) {
  if (key === 'colorful' && !state.coverEffects.ring) return;
  state.coverEffects[key] = !state.coverEffects[key];
  syncCoverEffectsButton();
}

document.addEventListener('pointerdown', (e) => {
  if (!state.coverEffectsPopoverOpen) return;
  const anchor = document.querySelector('.fp-effects-anchor');
  const pop = document.getElementById('fp-effects-popover');
  if ((!anchor || !anchor.contains(e.target)) && (!pop || !pop.contains(e.target))) {
    closeCoverEffectsPopover();
  }
});

// 合并自 wave-motion.html：全屏播放页氛围背景音波与双线交织环实时绘制（暂停态丝滑消隐不显示）
let waveMotionRaf = null;
let wavePhase = 0;
let waveGain = 0;
let waveLastTs = 0;

function drawWaveRingCanvas(canvas, t, gain) {
  const w = canvas.clientWidth;
  const h = canvas.clientHeight;
  if (!w || !h) return;
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  if (canvas.width !== Math.round(w * ratio) || canvas.height !== Math.round(h * ratio)) {
    canvas.width = Math.round(w * ratio);
    canvas.height = Math.round(h * ratio);
  }
  const ctx = canvas.getContext('2d');
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
  ctx.clearRect(0, 0, w, h);
  if (gain <= 0.005) return;
  if (isSpring() && state.coverEffects.ambient) drawPulse(ctx, w, t, gain);
  if (!state.coverEffects.ring) return;
  const style = getComputedStyle(document.documentElement);
  const primary = style.getPropertyValue('--color-primary').trim() || '#D9434F';
  const isDark = state.themeMode === 'dark';
  const palette = isDark
    ? ['#5ee8ff', '#818dff', '#c08bff', '#ff77ba', '#ffad6b', '#49e5bc']
    : ['#008fc7', '#3658fa', '#9342ec', '#e42a86', '#ef7727', '#009e82'];
  ctx.save();
  ctx.translate(w / 2, h / 2);
  ctx.lineJoin = 'round';
  ctx.lineCap = 'round';
  const samples = 240;
  for (let j = 0; j < 2; j++) {
    ctx.beginPath();
    for (let i = 0; i <= samples; i++) {
      const a = (2 * Math.PI * i) / samples;
      const wave = 0.56 * Math.sin(10 * a - 3 * t + j * 2.8)
        + 0.29 * Math.sin(15 * a + 4 * t - j * 2)
        + 0.15 * Math.cos(23 * a - 5 * t + j);
      const radius = w * (0.402 + 0.083 * ((1 + wave) / 2) ** 2);
      const x = radius * Math.cos(a);
      const y = radius * Math.sin(a);
      if (i === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.closePath();
    const useGrad = state.coverEffects.colorful && typeof ctx.createConicGradient === 'function';
    if (useGrad) {
      const grad = ctx.createConicGradient(-Math.PI / 2 + j * Math.PI / 3, 0, 0);
      palette.forEach((shade, idx) => grad.addColorStop(idx / palette.length, shade));
      grad.addColorStop(1, palette[0]);
      ctx.strokeStyle = grad;
    } else {
      ctx.strokeStyle = primary;
    }
    ctx.globalAlpha = gain * (j === 0 ? 0.9 : (useGrad ? 0.7 : 0.46));
    ctx.lineWidth = Math.max(1.5, w * 0.0052);
    ctx.stroke();
  }
  ctx.restore();
}

function drawWaveBgCanvas(canvas, t, gain) {
  const w = canvas.clientWidth;
  const h = canvas.clientHeight;
  if (!w || !h) return;
  const ratio = Math.min(window.devicePixelRatio || 1, 2);
  if (canvas.width !== Math.round(w * ratio) || canvas.height !== Math.round(h * ratio)) {
    canvas.width = Math.round(w * ratio);
    canvas.height = Math.round(h * ratio);
  }
  const ctx = canvas.getContext('2d');
  ctx.setTransform(ratio, 0, 0, ratio, 0, 0);
  ctx.clearRect(0, 0, w, h);
  if (!state.coverEffects.ambient || gain <= 0.005) return;
  if (isSpring()) {
    ctx.globalAlpha = 1;
    drawLanternLight(ctx, w, h, t, gain);
    return;
  }
  const style = getComputedStyle(document.documentElement);
  ctx.strokeStyle = style.getPropertyValue('--color-primary').trim() || '#D9434F';
  ctx.lineCap = 'round';
  ctx.lineWidth = 1.3;
  ctx.globalAlpha = 0.14 * gain;
  for (let j = 0; j < 19; j++) {
    ctx.beginPath();
    for (let x = 0; x <= w; x += 4) {
      const u = x / w;
      const y = h * (0.31 + 0.006 * j + 0.062 * Math.sin(u * 6 + t * 1.5 + j * 0.17) + 0.024 * Math.cos(u * 12 - t - j * 0.12));
      if (x === 0) ctx.moveTo(x, y); else ctx.lineTo(x, y);
    }
    ctx.stroke();
  }
}

function wavesActive() {
  return !limitedMotion.matches && !document.hidden && state.isFullPlayerOpen &&
    (!isSpring() || !document.getElementById('player-art').classList.contains('moving')) &&
    typeof getPlayerPage === 'function' && getPlayerPage() === 'cover' && state.isPlaying &&
    (state.coverEffects.ambient || state.coverEffects.ring);
}
limitedMotion.addEventListener('change', ensureWaveMotionLoop);
document.addEventListener('visibilitychange', ensureWaveMotionLoop);
document.addEventListener('skinpaint', syncCoverEffectsButton);

function ensureWaveMotionLoop() {
  const bg = document.getElementById('fp-wave-bg');
  const ring = document.getElementById('fp-wave-ring');
  // 歌词模式下画布已隐藏，尺寸为零，直接清除上一帧，避免返回时闪现。
  if (bg?.closest('.lyrics-mode')) {
    if (waveMotionRaf) cancelAnimationFrame(waveMotionRaf);
    waveMotionRaf = null;
    waveGain = 0;
    for (const canvas of [bg, ring]) {
      if (canvas) canvas.getContext('2d').clearRect(0,0,canvas.width,canvas.height);
    }
    return;
  }
  if (limitedMotion.matches || document.hidden || (!wavesActive() && waveGain <= 0.005)) {
    waveGain = 0;
    if (waveMotionRaf) {
      cancelAnimationFrame(waveMotionRaf);
      waveMotionRaf = null;
    }
    if (bg) drawWaveBgCanvas(bg, wavePhase, 0);
    if (ring) drawWaveRingCanvas(ring, wavePhase, 0);
    return;
  }
  if (waveMotionRaf) return;
  waveLastTs = performance.now();
  const tick = (now) => {
    const dt = Math.min(0.05, (now - waveLastTs) / 1000);
    waveLastTs = now;
    const activeNow = wavesActive();
    const targetGain = activeNow ? 1 : 0;
    const step = dt * (activeNow ? 4.5 : 6.0);
    waveGain = targetGain > waveGain
      ? Math.min(1, waveGain + step)
      : Math.max(0, waveGain - step);
    if (waveGain > 0) wavePhase += dt * 1.1;
    if (bg) drawWaveBgCanvas(bg, wavePhase, waveGain);
    if (ring) drawWaveRingCanvas(ring, wavePhase, waveGain);
    if (activeNow || waveGain > 0.005) {
      waveMotionRaf = requestAnimationFrame(tick);
    } else {
      waveGain = 0;
      waveMotionRaf = null;
    }
  };
  waveMotionRaf = requestAnimationFrame(tick);
}

registerGlobals({
  syncCoverEffectsButton,
  renderCoverEffectsPopover,
  toggleCoverEffectsPopover,
  closeCoverEffectsPopover,
  toggleCoverEffect,
  drawWaveRingCanvas,
  drawWaveBgCanvas,
  ensureWaveMotionLoop,
});

export {
  syncCoverEffectsButton,
  renderCoverEffectsPopover,
  toggleCoverEffectsPopover,
  closeCoverEffectsPopover,
  toggleCoverEffect,
  drawWaveRingCanvas,
  drawWaveBgCanvas,
  ensureWaveMotionLoop,
};
