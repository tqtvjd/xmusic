import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

/* ============================================================
   自动 / 手动换源播放弹窗（原型演示）
   ============================================================ */
const SWITCH_SOURCE_PLATFORMS = [
  { id: 'wy', name: '网易云音乐', alias: '小云音乐', short: '小云', char: '云' },
  { id: 'tx', name: 'QQ音乐', alias: '小企音乐', short: '小企', char: '企' },
  { id: 'kw', name: '酷我音乐', alias: '小蜗音乐', short: '小蜗', char: '蜗' },
  { id: 'kg', name: '酷狗音乐', alias: '小枸音乐', short: '小枸', char: '枸' },
  { id: 'mg', name: '咪咕音乐', alias: '小咪音乐', short: '小咪', char: '咪' },
  { id: 'qs', name: '汽水音乐', alias: '小汽音乐', short: '小汽', char: '汽' }
];
let switchSourceTrackId = null;
let switchTimer;
let switchStatus = 'normal';

function previewMissingLyrics() {
  jumpTo('mine');
  state.lyricStatus = 'empty';
  renderLyricLines();
  showPlayer('cover');
}

function previewSwitch(result) {
  jumpTo('mine');
  showPlayer('cover', true);
  openSwitchSourceDialog(state.currentTrackId, result);
}

function searchSwitchCandidates(result = 'normal') {
  clearTimeout(switchTimer);
  switchStatus = 'loading';
  renderSwitchSourceDialog();
  switchTimer = setTimeout(() => {
    switchStatus = result;
    renderSwitchSourceDialog();
  }, 800);
}

function resolveSwitchSourcePlatform(platformKey) {
  return SWITCH_SOURCE_PLATFORMS.find(
    p => p.name === platformKey || p.alias === platformKey || p.id === platformKey
  ) || { id: 'other', name: platformKey, alias: platformKey, short: platformKey, char: String(platformKey || '源').slice(0, 1) };
}

function buildSwitchSourceCandidates(track) {
  const currentPlatform = state.switchedTrackPlatforms[track.id] || track.platform;
  const baseDurations = {
    '网易云音乐': track.duration || '04:29',
    'QQ音乐': track.duration || '04:29',
    '酷我音乐': '04:30',
    '酷狗音乐': '04:28',
    '咪咕音乐': '04:29',
    '汽水音乐': '04:31'
  };
  const items = SWITCH_SOURCE_PLATFORMS.map(p => {
    const isCurrent = p.name === currentPlatform || p.alias === currentPlatform;
    return {
      platformId: p.id,
      platformName: p.name,
      aliasName: p.alias,
      shortName: p.short,
      compactChar: p.char,
      name: track.name,
      artist: track.artist,
      album: track.album || '单曲',
      duration: baseDurations[p.name] || '04:20',
      isCurrent,
      matchLabel: ''
    };
  });
  // 当前播放源置顶，其余按匹配度依次排布
  const currentItem = items.find(c => c.isCurrent);
  const others = items.filter(c => !c.isCurrent).map((c, idx) => ({
    ...c,
    matchLabel: idx === 0 ? '最佳匹配' : (idx <= 2 ? '高匹配' : '同曲候选')
  }));
  return currentItem
    ? [{ ...currentItem, matchLabel: '当前播放' }, ...others]
    : others;
}

function openSwitchSourceDialog(trackId, result = 'normal') {
  const targetId = trackId || state.currentTrackId;
  const t = findTrackById(targetId);
  if (!t) return;
  switchSourceTrackId = t.id;
  searchSwitchCandidates(result);
  document.getElementById('switch-source-scrim')?.classList.add('active');
}

function closeSwitchSourceDialog() {
  clearTimeout(switchTimer);
  document.getElementById('switch-source-scrim')?.classList.remove('active');
  switchSourceTrackId = null;
}

function applySwitchSource(platformName, isAuto = false) {
  const t = findTrackById(switchSourceTrackId || state.currentTrackId);
  if (!t) return;
  const currentPlatform = state.switchedTrackPlatforms[t.id] || t.platform;
  if (!isAuto && platformName === currentPlatform) {
    closeSwitchSourceDialog();
    return;
  }
  if (platformName === t.platform) {
    delete state.switchedTrackPlatforms[t.id];
  } else {
    state.switchedTrackPlatforms[t.id] = platformName;
  }
  if (state.currentTrackId !== t.id) {
    playTrack(t.id);
  } else {
    renderMiniAndFullPlayer();
  }
  closeSwitchSourceDialog();
  if (!isAuto) {
    const meta = resolveSwitchSourcePlatform(platformName);
    showProtoToast(`已换源至 ${meta.alias} 播放`);
  }
}

function simulateAutoSwitchSource() {
  const t = findTrackById(switchSourceTrackId || state.currentTrackId);
  if (!t) return;
  const currentPlatform = state.switchedTrackPlatforms[t.id] || t.platform;
  const fallback = SWITCH_SOURCE_PLATFORMS.find(p => p.name !== currentPlatform) || SWITCH_SOURCE_PLATFORMS[0];
  applySwitchSource(fallback.name, true);
}

function renderSwitchSourceDialog() {
  const sheet = document.getElementById('switch-source-sheet');
  const t = findTrackById(switchSourceTrackId);
  if (!sheet || !t) return;
  const candidates = buildSwitchSourceCandidates(t).filter(c => c.isCurrent || switchStatus === 'normal');
  sheet.innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">换源播放</h3>
      <button class="icon-btn" style="width:32px;height:32px;" onclick="closeSwitchSourceDialog()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <div class="switch-source-list" role="radiogroup" aria-label="选择音源">
      ${candidates.map(c => `
        <div class="switch-source-row ${c.isCurrent ? 'active' : ''}" role="radio" aria-checked="${c.isCurrent ? 'true' : 'false'}" onclick="applySwitchSource('${c.platformName}', false)">
          <span class="fav-picker-checkbox">${c.isCurrent ? ICONS.check : ''}</span>
          <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:2px;">
            <div class="switch-source-row-head">
              <div style="flex:1;min-width:0;font-size:13px;font-weight:600;color:${c.isCurrent ? 'var(--color-on-primary-container)' : 'var(--color-on-surface)'};white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${c.name}</div>
              <span class="source-match-tag" style="color:${c.isCurrent || c.matchLabel === '最佳匹配' ? 'var(--color-primary)' : 'var(--color-on-surface-variant)'};">${c.matchLabel}</span>
            </div>
            <div class="switch-source-row-sub">
              <div style="flex:1;min-width:0;font-size:11px;color:${c.isCurrent ? 'var(--color-on-primary-container)' : 'var(--color-on-surface-variant)'};opacity:0.86;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${c.artist} · ${c.album}</div>
              <span class="source-meta-tail" title="${c.aliasName}" style="color:${c.isCurrent ? 'var(--color-on-primary-container)' : 'var(--color-on-surface-variant)'};">${c.compactChar} · ${c.duration}</span>
            </div>
          </div>
        </div>
      `).join('')}
    </div>
    ${switchStatus === 'loading' ? '<div class="import-progress" role="status">正在搜索其他平台同曲…</div>' : ''}
    ${switchStatus === 'error' ? `<div class="cached-error" role="alert">搜索其他平台同曲失败<button class="text-action-btn" onclick="searchSwitchCandidates()">重新搜索</button></div>` : ''}
    ${switchStatus === 'empty' ? '<p class="fav-caption" role="status">暂未找到其他平台可替换同曲</p>' : ''}
    <div style="display:flex;justify-content:flex-end;gap:8px;">
      <button class="btn-tonal-pill" style="height:36px;padding:0 16px;" onclick="closeSwitchSourceDialog()">关闭</button>
    </div>
  `;
}

registerGlobals({
  previewMissingLyrics,
  previewSwitch,
  searchSwitchCandidates,
  resolveSwitchSourcePlatform,
  buildSwitchSourceCandidates,
  openSwitchSourceDialog,
  closeSwitchSourceDialog,
  applySwitchSource,
  simulateAutoSwitchSource,
  renderSwitchSourceDialog,
});

export {
  SWITCH_SOURCE_PLATFORMS,
  previewMissingLyrics,
  previewSwitch,
  searchSwitchCandidates,
  resolveSwitchSourcePlatform,
  buildSwitchSourceCandidates,
  openSwitchSourceDialog,
  closeSwitchSourceDialog,
  applySwitchSource,
  simulateAutoSwitchSource,
  renderSwitchSourceDialog,
};
