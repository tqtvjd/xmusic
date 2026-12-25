import './audio-effects.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

const EQ_BAND_FREQS = ['60Hz', '230Hz', '910Hz', '3.6kHz', '14kHz'];
const EQ_PRESETS = [
  { id: 'pop', label: '流行', bands: [2.0, 1.0, 0.0, 1.5, 2.5] },
  { id: 'rock', label: '摇滚', bands: [4.5, 2.0, -1.0, 2.5, 4.0] },
  { id: 'classical', label: '古典', bands: [3.0, 1.5, 0.0, 2.0, 3.5] },
  { id: 'jazz', label: '爵士', bands: [2.5, 1.0, 1.5, 1.0, 2.0] },
  { id: 'vocal', label: '人声', bands: [-1.5, 1.0, 4.0, 2.5, 0.5] },
  { id: 'bass', label: '重低音', bands: [6.0, 4.0, 0.0, 0.0, 0.5] },
  { id: 'electronic', label: '电子', bands: [5.0, 2.5, -1.5, 2.0, 4.5] },
  { id: 'custom', label: '自定义', bands: null }
];
const LOUDNESS_OPTIONS = [
  { id: 'light', label: '轻度', sub: '+2 dB' },
  { id: 'standard', label: '标准', sub: '+4 dB' },
  { id: 'strong', label: '强力', sub: '+6 dB' }
];
const CROSSFADE_OPTIONS = [
  { sec: 0, label: '关闭', sub: '直接切换' },
  { sec: 2, label: '2 秒', sub: '轻柔衔接' },
  { sec: 4, label: '4 秒', sub: '平滑过渡' },
  { sec: 6, label: '6 秒', sub: '舒缓渐变' }
];

function isAnyAudioEffectEnabled() {
  const ae = state.audioEffects;
  return Boolean(ae.equalizerEnabled || ae.loudnessEnabled || ae.crossfadeSeconds > 0);
}

function getAudioEffectsSummary() {
  const ae = state.audioEffects;
  const parts = [];
  if (ae.equalizerEnabled) {
    const preset = EQ_PRESETS.find(p => p.id === ae.presetId);
    parts.push(`均衡器 · ${preset ? preset.label : '自定义'}`);
  }
  if (ae.loudnessEnabled) {
    const opt = LOUDNESS_OPTIONS.find(o => o.id === ae.loudnessLevel) || LOUDNESS_OPTIONS[1];
    parts.push(`响度 ${opt.sub}`);
  }
  if (ae.crossfadeSeconds > 0) {
    parts.push(`渐入渐出 ${ae.crossfadeSeconds}s`);
  }
  return parts.length ? parts.join(' · ') : '均衡器、响度均衡与切歌渐入渐出';
}

function buildEqButtonSvg(active) {
  const badge = active ? 'ON' : 'OFF';
  return `
    <svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
      <path d="M6.2 5.5v4.6M6.2 15.1v3.4M12 5.5v5.6M17.8 5.5v5.6"/>
      <circle cx="6.2" cy="12.6" r="2.2"/>
      <text x="15.2" y="19.2" text-anchor="middle" fill="currentColor" stroke="none" font-size="6.4" font-weight="800" font-family="system-ui, -apple-system, sans-serif" letter-spacing="-0.2">${badge}</text>
    </svg>
  `;
}

function syncPlayerEqButton() {
  const btn = document.getElementById('fp-eq-btn');
  if (!btn) return;
  const active = isAnyAudioEffectEnabled();
  btn.classList.toggle('active', active);
  btn.setAttribute('aria-pressed', String(active));
  btn.title = active ? `播放音效：${getAudioEffectsSummary()}` : '播放音效（未开启）';
  btn.innerHTML = buildEqButtonSvg(active);
  syncCoverEffectsButton();
}

function toggleEqualizerEnabled() {
  state.audioEffects.equalizerEnabled = !state.audioEffects.equalizerEnabled;
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
}

function selectEqPreset(presetId) {
  const preset = EQ_PRESETS.find(p => p.id === presetId);
  if (!preset) return;
  state.audioEffects.equalizerEnabled = true;
  state.audioEffects.presetId = presetId;
  if (preset.bands) {
    state.audioEffects.bandLevelsDb = [...preset.bands];
  }
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
}

function updateEqBand(index, rawValue) {
  const val = Math.max(-12, Math.min(12, Number(rawValue)));
  const wasDisabled = !state.audioEffects.equalizerEnabled;
  const wasPreset = state.audioEffects.presetId;
  state.audioEffects.equalizerEnabled = true;
  state.audioEffects.presetId = 'custom';
  state.audioEffects.bandLevelsDb[index] = val;
  if (wasDisabled) {
    renderAudioEffectsOverlay();
  } else {
    const col = document.querySelector(`#overlay-audio-effects .ae-eq-col[data-band="${index}"]`);
    if (col) {
      const dbText = val > 0 ? `+${val.toFixed(1)}` : val.toFixed(1);
      const pct = ((val + 12) / 24) * 100;
      const fillTop = val >= 0 ? (100 - pct) : 50;
      const fillHeight = Math.abs(pct - 50);
      col.classList.toggle('neutral', val === 0);
      const dbEl = col.querySelector('.ae-eq-db');
      if (dbEl) dbEl.textContent = dbText;
      const fillEl = col.querySelector('.ae-eq-fill');
      if (fillEl) {
        fillEl.style.top = `${fillTop}%`;
        fillEl.style.height = `${fillHeight}%`;
      }
      const rangeEl = col.querySelector('.ae-eq-range');
      if (rangeEl) rangeEl.setAttribute('aria-label', `${EQ_BAND_FREQS[index]} 增益 ${dbText} dB`);
    }
    if (wasPreset !== 'custom') {
      document.querySelectorAll('#overlay-audio-effects .ae-preset-chip').forEach(btn => {
        btn.classList.toggle('active', btn.dataset.preset === 'custom');
      });
    }
  }
  renderSettings();
  syncPlayerEqButton();
}

function resetEqBands() {
  state.audioEffects.presetId = 'custom';
  state.audioEffects.bandLevelsDb = [0, 0, 0, 0, 0];
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
  showProtoToast('均衡器已归零');
}

function toggleLoudnessEnabled() {
  state.audioEffects.loudnessEnabled = !state.audioEffects.loudnessEnabled;
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
}

function selectLoudnessLevel(levelId) {
  state.audioEffects.loudnessEnabled = true;
  state.audioEffects.loudnessLevel = levelId;
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
}

function selectCrossfadeSeconds(seconds) {
  state.audioEffects.crossfadeSeconds = seconds;
  renderAudioEffectsOverlay();
  renderSettings();
  syncPlayerEqButton();
}

function renderAudioEffectsOverlay() {
  const el = document.getElementById('overlay-audio-effects');
  el.classList.toggle('active', state.showAudioEffectsOverlay);
  syncPlayerEqButton();
  if (!state.showAudioEffectsOverlay) return;

  const ae = state.audioEffects;
  const backLabel = state.audioEffectsFromPlayer ? '返回播放' : '返回设置';
  const showOffloadNotice = state.audioOffload && (ae.equalizerEnabled || ae.loudnessEnabled);

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeAudioEffectsOverlay()" aria-label="${backLabel}">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;">${backLabel}</span>
    </div>
    <div class="overlay-scroll">
      <h2 class="page-title" style="margin-top:4px;">播放音效</h2>
      <p style="font-size:13px;line-height:1.55;color:var(--color-on-surface-variant);margin:4px 0 14px;">实时微调听感曲线、平衡多平台音量落差，并让切歌过渡更顺滑。</p>

      <div class="ae-section-card">
        <div class="ae-head-row">
          <div class="ae-head-copy">
            <div class="ae-head-title">均衡器（EQ）</div>
            <div class="ae-head-sub">5 段频率微调（-12 dB ~ +12 dB），切换预设即时生效</div>
          </div>
          <button type="button" class="m3-switch ae-switch-btn ${ae.equalizerEnabled ? 'on' : ''}" role="switch" aria-label="开启均衡器" aria-checked="${ae.equalizerEnabled}" onclick="toggleEqualizerEnabled()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
        <div class="${ae.equalizerEnabled ? '' : 'ae-disabled-body'}">
          <div class="ae-preset-grid" role="radiogroup" aria-label="均衡器预设">
            ${EQ_PRESETS.map(p => `
              <button type="button" class="ae-preset-chip ${ae.presetId === p.id ? 'active' : ''}" data-preset="${p.id}" onclick="selectEqPreset('${p.id}')">${p.label}</button>
            `).join('')}
          </div>
          <div class="ae-eq-panel">
            <div class="ae-eq-bands">
              <div class="ae-eq-zero-line"></div>
              ${EQ_BAND_FREQS.map((freq, idx) => {
                const db = ae.bandLevelsDb[idx] || 0;
                const dbText = db > 0 ? `+${db.toFixed(1)}` : db.toFixed(1);
                const pct = ((db + 12) / 24) * 100;
                const fillTop = db >= 0 ? (100 - pct) : 50;
                const fillHeight = Math.abs(pct - 50);
                return `
                  <div class="ae-eq-col ${db === 0 ? 'neutral' : ''}" data-band="${idx}">
                    <span class="ae-eq-db">${dbText}</span>
                    <div class="ae-eq-slider-box">
                      <div class="ae-eq-track">
                        <div class="ae-eq-fill" style="top:${fillTop}%;height:${fillHeight}%;"></div>
                      </div>
                      <input type="range" class="ae-eq-range" min="-12" max="12" step="0.5" value="${db}" aria-label="${freq} 增益 ${dbText} dB" oninput="updateEqBand(${idx}, this.value)" />
                    </div>
                    <span class="ae-eq-freq">${freq}</span>
                  </div>
                `;
              }).join('')}
            </div>
            <div class="ae-eq-footer">
              <span class="ae-eq-scale-hint">单位：dB · 虚线为 0 dB 基准</span>
              <button type="button" class="ae-reset-btn" onclick="resetEqBands()">归零</button>
            </div>
          </div>
        </div>
      </div>

      <div class="ae-section-card">
        <div class="ae-head-row">
          <div class="ae-head-copy">
            <div class="ae-head-title">响度均衡</div>
            <div class="ae-head-sub">温和提升偏小声轨的听感响度，减少多平台混播的音量落差</div>
          </div>
          <button type="button" class="m3-switch ae-switch-btn ${ae.loudnessEnabled ? 'on' : ''}" role="switch" aria-label="开启响度均衡" aria-checked="${ae.loudnessEnabled}" onclick="toggleLoudnessEnabled()">
            <span class="m3-switch-thumb"></span>
          </button>
        </div>
        <div class="ae-seg-row cols-3 ${ae.loudnessEnabled ? '' : 'ae-disabled-body'}">
          ${LOUDNESS_OPTIONS.map(opt => `
            <button type="button" class="ae-seg-btn ${ae.loudnessLevel === opt.id ? 'active' : ''}" onclick="selectLoudnessLevel('${opt.id}')">
              <span class="ae-seg-main">${opt.label}</span>
              <span class="ae-seg-sub">${opt.sub}</span>
            </button>
          `).join('')}
        </div>
      </div>

      <div class="ae-section-card">
        <div class="ae-head-row">
          <div class="ae-head-copy">
            <div class="ae-head-title">切歌渐入渐出</div>
            <div class="ae-head-sub">曲目切换与起播时执行平滑音量过渡，避免生硬中断</div>
          </div>
        </div>
        <div class="ae-seg-row cols-4">
          ${CROSSFADE_OPTIONS.map(opt => `
            <button type="button" class="ae-seg-btn ${ae.crossfadeSeconds === opt.sec ? 'active' : ''}" onclick="selectCrossfadeSeconds(${opt.sec})">
              <span class="ae-seg-main">${opt.label}</span>
              <span class="ae-seg-sub">${opt.sub}</span>
            </button>
          `).join('')}
        </div>
      </div>

      ${showOffloadNotice ? `
        <div class="ae-offload-banner" role="status">
          <span style="flex-shrink:0;color:var(--color-primary);font-weight:700;">提示</span>
          <span>当前已开启<strong>省电播放</strong>，启用均衡器或响度均衡期间将自动切回常规音频通路以确保音效生效，关闭音效后自动恢复。</span>
        </div>
      ` : ''}
    </div>
  `;
}

function openAudioEffectsOverlay(fromPlayer = false) {
  state.audioEffectsFromPlayer = Boolean(fromPlayer);
  state.showAudioEffectsOverlay = true;
  syncChromeVisibility();
  renderAudioEffectsOverlay();
}

function closeAudioEffectsOverlay() {
  state.showAudioEffectsOverlay = false;
  syncChromeVisibility();
  renderAudioEffectsOverlay();
  renderSettings();
}

registerGlobals({
  isAnyAudioEffectEnabled,
  getAudioEffectsSummary,
  buildEqButtonSvg,
  syncPlayerEqButton,
  toggleEqualizerEnabled,
  selectEqPreset,
  updateEqBand,
  resetEqBands,
  toggleLoudnessEnabled,
  selectLoudnessLevel,
  selectCrossfadeSeconds,
  renderAudioEffectsOverlay,
  openAudioEffectsOverlay,
  closeAudioEffectsOverlay,
});

export {
  isAnyAudioEffectEnabled,
  getAudioEffectsSummary,
  buildEqButtonSvg,
  syncPlayerEqButton,
  toggleEqualizerEnabled,
  selectEqPreset,
  updateEqBand,
  resetEqBands,
  toggleLoudnessEnabled,
  selectLoudnessLevel,
  selectCrossfadeSeconds,
  renderAudioEffectsOverlay,
  openAudioEffectsOverlay,
  closeAudioEffectsOverlay,
};
