import './cached-audio.css';
import { registerGlobals } from '../../core/registry.js';
import { escapeHtml } from '../../core/utils.js';
import { ICONS } from '../../components/icons.js';
import { CACHE_LIMITS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

const CACHE_SORT_OPTIONS = [
  { id: 'recent', label: '最近播放' },
  { id: 'size', label: '体积最大' },
  { id: 'quality', label: '音质最高' },
  { id: 'title', label: '歌名 A–Z' },
];

const QUALITY_FILTERS = [
  { id: 'all', label: '全部' },
  { id: 'lossless', label: '无损' },
  { id: 'hq', label: '高品质' },
  { id: 'standard', label: '标准' },
];

const QUALITY_ORDER = {
  FLAC24: 4,
  FLAC: 3,
  '320k': 2,
  '128k': 1,
};

function roundMb(val) {
  return Math.round(Math.max(0, Number(val) || 0) * 10) / 10;
}

function parseCacheLimitMb(limitLabel) {
  if (!limitLabel || limitLabel === '关闭' || limitLabel === '不限') return null;
  if (limitLabel.endsWith('GB')) {
    const gb = parseFloat(limitLabel);
    return Number.isFinite(gb) ? gb * 1024 : null;
  }
  const mb = parseFloat(limitLabel);
  return Number.isFinite(mb) ? mb : null;
}

function qualityBadgeMeta(quality) {
  if (quality === 'FLAC24') return { text: 'Hi-Res', cls: '' };
  if (quality === 'FLAC') return { text: 'FLAC', cls: '' };
  if (quality === '320k') return { text: '320k', cls: 'hq' };
  return { text: '128k', cls: 'std' };
}

function matchesQualityFilter(quality, filterId) {
  if (filterId === 'lossless') return quality === 'FLAC' || quality === 'FLAC24';
  if (filterId === 'hq') return quality === '320k';
  if (filterId === 'standard') return quality === '128k';
  return true;
}

function getCachedAudioStats() {
  const ca = state.cachedAudio;
  const disabled = state.cacheLimit === '关闭';
  const emptyDemo = state.viewState === 'empty';
  const validEntries = (disabled || emptyDemo)
    ? []
    : ca.entries.filter(entry => Boolean(findTrackById(entry.trackId)));
  const completeMb = roundMb(validEntries.reduce((sum, item) => sum + (item.sizeMb || 0), 0));
  const validFragments = (disabled || emptyDemo)
    ? []
    : (ca.fragments || []).filter(frag => Boolean(findTrackById(frag.trackId)));
  const fragSum = validFragments.reduce((sum, item) => sum + (item.cachedMb || 0), 0);
  const unknownFragMb = (disabled || emptyDemo) ? 0 : roundMb(ca.unidentifiedFragmentMb || 0);
  const incompleteMb = roundMb(fragSum + unknownFragMb);
  const unknownMb = disabled || emptyDemo ? 0 : roundMb(ca.unidentifiedMb || 0);
  const audioTotalMb = roundMb(completeMb + incompleteMb + unknownMb);
  const otherMb = emptyDemo ? 0 : roundMb(state.cacheOtherUsedMb || 0);
  const totalMb = roundMb(audioTotalMb + otherMb);
  const limitMb = parseCacheLimitMb(state.cacheLimit);

  // 保持与设置等旧读取口兼容
  state.cacheAudioUsedMb = Math.round(audioTotalMb);

  return {
    count: validEntries.length,
    fragmentCount: validFragments.length,
    unidentifiedFragmentMb: unknownFragMb,
    completeMb,
    unknownMb,
    incompleteMb,
    audioTotalMb,
    otherMb,
    totalMb,
    limitMb,
    limitLabel: state.cacheLimit,
    disabled,
  };
}

function getFilteredSortedCachedEntries() {
  const ca = state.cachedAudio;
  const disabled = state.cacheLimit === '关闭';
  if (disabled || state.viewState === 'empty') return [];

  const query = (ca.searchQuery || '').trim().toLowerCase();
  const list = ca.entries
    .map(entry => ({ entry, track: findTrackById(entry.trackId) }))
    .filter(item => {
      if (!item.track) return false;
      if (!matchesQualityFilter(item.entry.quality, ca.qualityFilter)) return false;
      if (!query) return true;
      return [item.track.name, item.track.artist, item.track.album]
        .some(field => (field || '').toLowerCase().includes(query));
    });

  const sortBy = ca.sortBy || 'recent';
  list.sort((a, b) => {
    if (sortBy === 'size') {
      return (b.entry.sizeMb || 0) - (a.entry.sizeMb || 0);
    }
    if (sortBy === 'quality') {
      const qDiff = (QUALITY_ORDER[b.entry.quality] || 0) - (QUALITY_ORDER[a.entry.quality] || 0);
      if (qDiff !== 0) return qDiff;
      return (b.entry.sizeMb || 0) - (a.entry.sizeMb || 0);
    }
    if (sortBy === 'title') {
      return a.track.name.localeCompare(b.track.name, 'zh-Hans-CN');
    }
    return (b.entry.lastTouchTs || 0) - (a.entry.lastTouchTs || 0);
  });
  return list;
}

function openCachedAudioOverlay(origin = 'mine') {
  state.cachedAudioOrigin = origin;
  state.cachedAudio.manageMode = false;
  state.cachedAudio.selectedKeys = [];
  state.showCachedAudioOverlay = true;
  syncChromeVisibility();
  renderCachedAudioOverlay();
}

function closeCachedAudioOverlay() {
  state.showCachedAudioOverlay = false;
  state.cachedAudio.manageMode = false;
  state.cachedAudio.selectedKeys = [];
  syncChromeVisibility();
  renderCachedAudioOverlay();
}

function openCacheLimitDialog() {
  showSettingsDialog('音频缓存上限', `
    <button type="button" class="icon-btn cache-dialog-close" onclick="closeDialog()" aria-label="关闭弹窗">${ICONS.closeRounded}</button>
    <p class="settings-caption" style="margin:0 0 14px;">超出上限时将自动清理较早播放的音频缓存；设为关闭后将清空现有音频缓存并停止写入。</p>
    <div class="cache-option-grid" role="radiogroup" aria-label="音频缓存上限">
      ${CACHE_LIMITS.map(limit => {
        const selected = state.cacheLimit === limit;
        return `
          <label class="quality-option-card ${selected ? 'active' : ''}">
            <input type="radio" name="cache-limit" value="${limit}" ${selected ? 'checked' : ''} onclick="selectCacheLimit(this.value)" />
            <span class="quality-option-title">${limit}</span>
            ${selected ? `<span class="search-source-check" aria-hidden="true">${ICONS.check}</span>` : ''}
          </label>
        `;
      }).join('')}
    </div>
  `);
}

function selectCacheLimit(limit) {
  if (limit === state.cacheLimit) {
    closeDialog();
    return;
  }
  const stats = getCachedAudioStats();
  if (limit === '关闭' && stats.audioTotalMb > 0) {
    showActionDialog(
      '关闭音频缓存并清空？',
      `当前已缓存 ${stats.audioTotalMb} MB 音频。关闭缓存将立即清空全部已缓存歌曲与临时片段，并停止后续写入（不影响收藏和试听记录）。是否确认？`,
      '<button class="btn-primary-pill fav-danger" onclick="confirmApplyCacheLimit(\'关闭\')">确认关闭并清空</button>'
    );
    return;
  }
  const newLimitMb = parseCacheLimitMb(limit);
  if (newLimitMb != null && newLimitMb < stats.audioTotalMb) {
    const excessMb = roundMb(stats.audioTotalMb - newLimitMb);
    showActionDialog(
      '释放超出上限的缓存？',
      `所选上限（${limit}）小于当前已缓存的 ${stats.audioTotalMb} MB，确认后将按最近最少播放顺序自动释放约 ${excessMb} MB 空间，是否继续？`,
      `<button class="btn-primary-pill fav-danger" onclick="confirmApplyCacheLimit('${escapeHtml(limit)}')">确认并释放</button>`
    );
    return;
  }
  applyCacheLimitSelection(limit);
}

function confirmApplyCacheLimit(limit) {
  const ca = state.cachedAudio;
  if (limit === '关闭') {
    ca.entries = [];
    ca.fragments = [];
    ca.unidentifiedMb = 0;
    ca.unidentifiedFragmentMb = 0;
    ca.manageMode = false;
    ca.selectedKeys = [];
    applyCacheLimitSelection(limit, true);
    return;
  }
  const newLimitMb = parseCacheLimitMb(limit);
  const stats = getCachedAudioStats();
  if (newLimitMb != null && newLimitMb < stats.audioTotalMb) {
    let remaining = stats.audioTotalMb;
    const candidates = [
      ...(ca.fragments || []).map(f => ({ type: 'frag', key: f.key, ts: f.lastTouchTs || 0, mb: f.cachedMb || 0 })),
      ...ca.entries.map(e => ({ type: 'entry', key: e.key, ts: e.lastTouchTs || 0, mb: e.sizeMb || 0 })),
    ].sort((a, b) => a.ts - b.ts);
    const removedEntries = new Set();
    const removedFrags = new Set();
    for (const item of candidates) {
      if (remaining <= newLimitMb) break;
      remaining = roundMb(remaining - item.mb);
      if (item.type === 'entry') removedEntries.add(item.key);
      else removedFrags.add(item.key);
    }
    ca.entries = ca.entries.filter(e => !removedEntries.has(e.key));
    ca.fragments = (ca.fragments || []).filter(f => !removedFrags.has(f.key));
    ca.selectedKeys = ca.selectedKeys.filter(k => !removedEntries.has(k));
    if (remaining > newLimitMb && (ca.unidentifiedFragmentMb || 0) > 0) {
      const cut = Math.min(ca.unidentifiedFragmentMb, remaining - newLimitMb);
      ca.unidentifiedFragmentMb = roundMb(ca.unidentifiedFragmentMb - cut);
      remaining = roundMb(remaining - cut);
    }
    if (remaining > newLimitMb && (ca.unidentifiedMb || 0) > 0) {
      const cut = Math.min(ca.unidentifiedMb, remaining - newLimitMb);
      ca.unidentifiedMb = roundMb(ca.unidentifiedMb - cut);
    }
    applyCacheLimitSelection(limit, true);
    return;
  }
  applyCacheLimitSelection(limit);
}

function patchCacheLimitSummaryDom() {
  const overlay = document.getElementById('overlay-cached-audio');
  const head = overlay?.querySelector('.cache-summary-head');
  if (!head) return false;
  const stats = getCachedAudioStats();
  const pct = stats.limitMb ? Math.min(100, Math.round((stats.audioTotalMb / stats.limitMb) * 100)) : 0;
  const meterHtml = stats.limitMb
    ? `<span class="cache-meter ${pct >= 85 ? 'warn' : ''}" style="--usage:${pct}%">${pct}%</span>`
    : ICONS.storage;
  const oldMeter = head.querySelector('.cache-meter') || head.firstElementChild;
  if (oldMeter && !oldMeter.classList.contains('cache-summary-usage')) {
    oldMeter.outerHTML = meterHtml;
  } else {
    head.insertAdjacentHTML('afterbegin', meterHtml);
  }
  const pillSpan = head.querySelector('.cache-limit-pill span');
  if (pillSpan) {
    pillSpan.textContent = stats.disabled ? '设置上限' : `上限 ${stats.limitLabel}`;
  }
  return true;
}

function applyCacheLimitSelection(limit, evicted = false) {
  const wasDisabled = state.cacheLimit === '关闭';
  const willDisable = limit === '关闭';
  state.cacheLimit = limit;
  if (willDisable && !evicted) {
    state.cachedAudio.entries = [];
    state.cachedAudio.fragments = [];
    state.cachedAudio.unidentifiedMb = 0;
    state.cachedAudio.unidentifiedFragmentMb = 0;
    state.cachedAudio.manageMode = false;
    state.cachedAudio.selectedKeys = [];
  }
  closeDialog();
  const patchedInPlace = !evicted && !wasDisabled && !willDisable &&
    state.showCachedAudioOverlay && state.viewState === 'normal' && patchCacheLimitSummaryDom();
  if (patchedInPlace) {
    globalThis.renderMine?.();
    globalThis.renderSettings?.();
  } else {
    renderAll();
  }
  showProtoToast(willDisable
    ? '已关闭音频缓存并清理音频文件'
    : (evicted ? `已将上限设为 ${limit} 并释放超出空间` : `音频缓存上限已设为 ${limit}`));
}

function openCachedFragmentsDialog() {
  const ca = state.cachedAudio;
  const list = (ca.fragments || [])
    .map(frag => ({ frag, track: findTrackById(frag.trackId) }))
    .filter(item => Boolean(item.track))
    .sort((a, b) => (b.frag.lastTouchTs || 0) - (a.frag.lastTouchTs || 0));
  const unknownFragMb = roundMb(ca.unidentifiedFragmentMb || 0);
  const title = list.length ? `临时片段（${list.length} 首）` : '临时片段';
  const rowsHtml = list.map(({ frag, track }) => {
    const badge = qualityBadgeMeta(frag.quality);
    const hasTotal = frag.totalMb != null && frag.totalMb > 0;
    const pct = hasTotal ? Math.min(99, Math.max(1, Math.round((frag.cachedMb / frag.totalMb) * 100))) : null;
    const sizeText = hasTotal
      ? `${frag.cachedMb} / ${frag.totalMb} MB`
      : `${frag.cachedMb} MB · 比例未知`;
    return `
      <div class="cache-frag-row" role="button" tabindex="0" onclick="playCachedFragmentTrack('${escapeHtml(track.id)}')">
        ${coverHtml(track.grad, 'cache-frag-cover', '', track)}
        <div class="cache-frag-info">
          <div class="cache-frag-name">${escapeHtml(track.name)}</div>
          <div class="cache-frag-sub">${escapeHtml(track.artist)}${track.album ? ` · ${escapeHtml(track.album)}` : ''}</div>
          <div class="cache-frag-meta">
            <span class="cache-quality-badge ${badge.cls}">${badge.text}</span>
            <span>${sizeText}</span>
            <span>·</span>
            <span>${escapeHtml(frag.lastTouchLabel || '')}</span>
          </div>
          ${pct != null ? `
            <div class="cache-frag-progress-row">
              <div class="cache-frag-progress"><span class="cache-frag-progress-fill" style="width:${pct}%"></span></div>
              <span class="cache-frag-pct">${pct}%</span>
            </div>
          ` : ''}
        </div>
        <button type="button" class="icon-btn cache-frag-del" aria-label="删除此临时片段" onclick="event.stopPropagation(); deleteSingleCachedFragment('${escapeHtml(frag.key)}')">
          ${ICONS.trashRounded}
        </button>
      </div>
    `;
  }).join('');

  showSettingsDialog(title, `
    <button type="button" class="icon-btn cache-dialog-close" onclick="closeDialog()" aria-label="关闭弹窗">${ICONS.closeRounded}</button>
    <p class="settings-caption" style="margin:0 0 12px;">未播放完整的缓冲片段；联网重播同音质歌曲时会自动续存，也可按需清理。</p>
    <div class="cache-frag-list">
      ${rowsHtml || '<p class="cache-frag-empty">暂无可识别曲目的临时片段。</p>'}
    </div>
    ${unknownFragMb > 0 ? `<p class="cache-frag-note">另含 ${unknownFragMb} MB 未识别临时片段（可在清理时一并移除）</p>` : ''}
    <div class="cache-frag-footer">
      <button type="button" class="cache-action-chip danger" onclick="confirmClearFragmentsOnly()">
        ${ICONS.trashRounded}
        <span>清空临时片段</span>
      </button>
      <button type="button" class="settings-dialog-action" onclick="closeDialog()">关闭</button>
    </div>
  `);
}

function playCachedFragmentTrack(trackId) {
  const track = findTrackById(trackId);
  if (!track) return;
  closeDialog();
  playTrack(track.id, [track]);
  showProtoToast('开始联网播放，将自动继续缓存');
}

function deleteSingleCachedFragment(key) {
  const ca = state.cachedAudio;
  ca.fragments = (ca.fragments || []).filter(f => f.key !== key);
  const remaining = ca.fragments.filter(f => Boolean(findTrackById(f.trackId))).length + ((ca.unidentifiedFragmentMb || 0) > 0 ? 1 : 0);
  if (remaining > 0) {
    openCachedFragmentsDialog();
  } else {
    closeDialog();
  }
  renderAll();
  showProtoToast('已删除临时片段');
}

function confirmClearFragmentsOnly() {
  state.cachedAudio.fragments = [];
  state.cachedAudio.unidentifiedFragmentMb = 0;
  closeDialog();
  renderAll();
  showProtoToast('已清空临时片段');
}

function requestClearNonCompleteCache() {
  const stats = getCachedAudioStats();
  const clearable = roundMb(stats.incompleteMb + stats.otherMb);
  if (clearable <= 0) return;
  showActionDialog(
    '清理碎片与其他缓存？',
    `将清理 ${stats.incompleteMb} MB 临时音频片段及 ${stats.otherMb} MB 图片与歌词缓存，保留已完整缓存的 ${stats.count} 首歌曲。`,
    '<button class="btn-primary-pill" onclick="confirmClearNonCompleteCache()">确认清理</button>'
  );
}

function confirmClearNonCompleteCache() {
  state.cachedAudio.fragments = [];
  state.cachedAudio.unidentifiedFragmentMb = 0;
  state.cacheOtherUsedMb = 0;
  closeDialog();
  renderAll();
  showProtoToast('已清理临时片段与图片歌词缓存');
}

function requestClearAllCache() {
  const stats = getCachedAudioStats();
  if (stats.totalMb <= 0) return;
  showActionDialog(
    '清空全部缓存？',
    `将清除全部 ${stats.count} 首已缓存歌曲、未识别音频、临时片段及图片歌词等缓存（共 ${stats.totalMb} MB），不影响收藏和试听记录。`,
    '<button class="btn-primary-pill fav-danger" onclick="confirmClearAllCache()">确认清空</button>'
  );
}

function confirmClearAllCache() {
  state.cachedAudio.entries = [];
  state.cachedAudio.fragments = [];
  state.cachedAudio.unidentifiedMb = 0;
  state.cachedAudio.unidentifiedFragmentMb = 0;
  state.cachedAudio.manageMode = false;
  state.cachedAudio.selectedKeys = [];
  state.cacheOtherUsedMb = 0;
  closeDialog();
  renderAll();
  showProtoToast('已清空全部本地缓存');
}

function toggleCachedAudioSearch() {
  state.cachedAudio.searchOpen = !state.cachedAudio.searchOpen;
  renderCachedAudioOverlay();
  if (state.cachedAudio.searchOpen) {
    document.getElementById('cached-audio-search-input')?.focus();
  }
}

function setCachedAudioSearchQuery(value) {
  state.cachedAudio.searchQuery = value || '';
  renderCachedAudioOverlay();
  const input = document.getElementById('cached-audio-search-input');
  if (input) {
    input.focus();
    const len = input.value.length;
    input.setSelectionRange?.(len, len);
  }
}

function clearCachedAudioSearchQuery() {
  state.cachedAudio.searchQuery = '';
  renderCachedAudioOverlay();
  document.getElementById('cached-audio-search-input')?.focus();
}

function cycleCachedAudioSort() {
  const idx = CACHE_SORT_OPTIONS.findIndex(item => item.id === state.cachedAudio.sortBy);
  const next = CACHE_SORT_OPTIONS[(idx + 1) % CACHE_SORT_OPTIONS.length];
  state.cachedAudio.sortBy = next.id;
  renderCachedAudioOverlay();
  showProtoToast(`已按「${next.label}」排序`);
}

function setCachedAudioQualityFilter(filterId) {
  state.cachedAudio.qualityFilter = filterId;
  renderCachedAudioOverlay();
}

function resetCachedAudioFilters() {
  state.cachedAudio.searchQuery = '';
  state.cachedAudio.qualityFilter = 'all';
  renderCachedAudioOverlay();
}

function toggleCachedAudioManageMode() {
  const ca = state.cachedAudio;
  ca.manageMode = !ca.manageMode;
  ca.selectedKeys = [];
  renderCachedAudioOverlay();
}

function toggleCachedAudioSelect(key) {
  const selected = state.cachedAudio.selectedKeys;
  const idx = selected.indexOf(key);
  if (idx >= 0) selected.splice(idx, 1);
  else selected.push(key);
  renderCachedAudioOverlay();
}

function toggleCachedAudioSelectAll() {
  const items = getFilteredSortedCachedEntries();
  const visibleKeys = items.map(item => item.entry.key);
  const allSelected = visibleKeys.length > 0 && visibleKeys.every(k => state.cachedAudio.selectedKeys.includes(k));
  if (allSelected) {
    state.cachedAudio.selectedKeys = state.cachedAudio.selectedKeys.filter(k => !visibleKeys.includes(k));
  } else {
    const merged = new Set([...state.cachedAudio.selectedKeys, ...visibleKeys]);
    state.cachedAudio.selectedKeys = Array.from(merged);
  }
  renderCachedAudioOverlay();
}

function requestDeleteSelectedCachedAudio() {
  const keys = state.cachedAudio.selectedKeys;
  if (!keys.length) return;
  const selectedSet = new Set(keys);
  const hidden = keys.length - getFilteredSortedCachedEntries().filter(({ entry }) => selectedSet.has(entry.key)).length;
  const totalMb = roundMb(
    state.cachedAudio.entries
      .filter(e => selectedSet.has(e.key))
      .reduce((sum, e) => sum + (e.sizeMb || 0), 0)
  );
  showActionDialog(
    `删除选中的 ${keys.length} 首缓存？`,
    `${hidden ? `包含当前筛选未显示的 ${hidden} 首。` : ''}将释放约 ${totalMb} MB 存储空间，不影响收藏和试听记录。`,
    '<button class="btn-primary-pill fav-danger" onclick="confirmDeleteSelectedCachedAudio()">确认删除</button>'
  );
}

function confirmDeleteSelectedCachedAudio() {
  const selectedSet = new Set(state.cachedAudio.selectedKeys);
  const count = selectedSet.size;
  state.cachedAudio.entries = state.cachedAudio.entries.filter(e => !selectedSet.has(e.key));
  state.cachedAudio.selectedKeys = [];
  state.cachedAudio.manageMode = false;
  closeDialog();
  renderAll();
  showProtoToast(`已删除 ${count} 首歌曲缓存`);
}

function deleteSingleCachedAudio(key) {
  const target = state.cachedAudio.entries.find(e => e.key === key);
  if (!target) return;
  const isPlayingCurrent = target.trackId === state.currentTrackId;
  state.cachedAudio.entries = state.cachedAudio.entries.filter(e => e.key !== key);
  state.cachedAudio.selectedKeys = state.cachedAudio.selectedKeys.filter(k => k !== key);
  renderAll();
  showProtoToast(isPlayingCurrent ? '已移除本地缓存（当前播放不受影响）' : '已删除本地缓存');
}

function openCachedTrackMenu(key, anchorEl) {
  const entry = state.cachedAudio.entries.find(e => e.key === key);
  const track = entry ? findTrackById(entry.trackId) : null;
  if (!entry || !track) return;
  const catIds = globalThis.getTrackCategoryIds?.(track.id) || [];
  const isFav = catIds.length > 0;
  openAnchoredMenu(anchorEl, '缓存歌曲操作', `
    <div class="track-more-list">
      <button class="track-more-item" role="menuitem" onclick="playNextInQueue('${track.id}');closeTrackMoreSheet()">
        ${ICONS.playNext}
        <span>下一首播放</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="addToQueue('${track.id}');closeTrackMoreSheet()">
        ${ICONS.queueTail}
        <span>加入播放队列末尾</span>
      </button>
      <button class="track-more-item ${isFav ? 'active-accent' : ''}" role="menuitem" onclick="closeTrackMoreSheet();openFavoriteCategoryPicker('${track.id}')">
        ${ICONS.heartAction(isFav)}
        <span>${isFav ? `收藏到分组 (${catIds.length})` : '添加到收藏'}</span>
      </button>
      <button class="track-more-item danger" role="menuitem" onclick="closeTrackMoreSheet();deleteSingleCachedAudio('${escapeHtml(entry.key)}')">
        ${ICONS.trashRounded}
        <span>删除此缓存</span>
      </button>
    </div>
  `);
}

function playCachedAudioCollection(startIndex = 0) {
  const items = getFilteredSortedCachedEntries();
  if (!items.length) return;
  const tracks = items.map(item => item.track);
  const safeIndex = Math.max(0, Math.min(startIndex, tracks.length - 1));
  playTrack(tracks[safeIndex].id, tracks);
}

function renderCachedAudioOverlay() {
  const el = document.getElementById('overlay-cached-audio');
  if (!el) return;
  el.classList.toggle('active', state.showCachedAudioOverlay);
  if (!state.showCachedAudioOverlay) {
    el.querySelector('.overlay-scroll')?.scrollTo(0, 0);
    return;
  }

  const ca = state.cachedAudio;
  const stats = getCachedAudioStats();
  const items = getFilteredSortedCachedEntries();
  const backLabel = state.cachedAudioOrigin === 'settings' ? '返回设置' : '返回我的';
  const sortOption = CACHE_SORT_OPTIONS.find(o => o.id === ca.sortBy) || CACHE_SORT_OPTIONS[0];
  const hasQuery = Boolean((ca.searchQuery || '').trim());
  const isDefaultView = state.viewState !== 'loading' && state.viewState !== 'error';

  const visibleKeys = items.map(item => item.entry.key);
  const allVisibleSelected = visibleKeys.length > 0 && visibleKeys.every(k => ca.selectedKeys.includes(k));

  const topBarHtml = ca.manageMode
    ? `
      <div class="top-nav-bar">
        <button type="button" class="icon-btn" onclick="toggleCachedAudioManageMode()" aria-label="退出管理">${ICONS.closeRounded}</button>
        <h2 class="cache-title">已选择 ${ca.selectedKeys.length} 首</h2>
        <button type="button" class="text-action-btn cache-manage-trigger" onclick="toggleCachedAudioSelectAll()" ${items.length ? '' : 'disabled'}>${allVisibleSelected ? '取消全选' : '全选'}</button>
      </div>
    `
    : `
      <div class="top-nav-bar">
        <button type="button" class="icon-btn" onclick="closeCachedAudioOverlay()" aria-label="${backLabel}">${ICONS.backRounded}</button>
        <h2 class="cache-title">${state.cachedAudioOrigin === 'settings' ? '本地缓存' : '已缓存歌曲'}</h2>
        ${isDefaultView && stats.count > 0
          ? `<button type="button" class="text-action-btn cache-manage-trigger" onclick="toggleCachedAudioManageMode()">管理</button>`
          : ''}
      </div>
    `;

  let bodyHtml = '';
  if (state.viewState === 'loading') {
    bodyHtml = renderSkeletonRows(6);
  } else if (state.viewState === 'error') {
    bodyHtml = `
      <div class="state-box" role="status">
        <div class="state-icon">${ICONS.warningTriangle(26)}</div>
        <p class="state-title">缓存索引读取失败</p>
        <p class="state-desc">请稍后重试或清空异常缓存目录。</p>
        <button type="button" class="btn-tonal-pill" onclick="setViewState('normal')">重新加载</button>
      </div>
    `;
  } else {
    const pct = stats.limitMb ? Math.min(100, Math.round((stats.audioTotalMb / stats.limitMb) * 100)) : 0;
    const clearableNonComplete = roundMb(stats.incompleteMb + stats.otherMb);
    const summaryCardHtml = `
      <section class="cache-summary-card" aria-label="本地缓存占用概览">
        <div class="cache-summary-head">
          ${stats.limitMb ? `
            <span class="cache-meter ${pct >= 85 ? 'warn' : ''}" style="--usage:${pct}%">${pct}%</span>
          ` : ICONS.storage}
          <div class="cache-summary-usage">
            <span class="cache-summary-label">音频缓存</span>
            <strong class="cache-summary-value">${stats.disabled ? '已关闭' : `${stats.audioTotalMb} <small>MB</small>`}</strong>
          </div>
          <button type="button" class="cache-limit-pill" onclick="openCacheLimitDialog()">
            <span>${stats.disabled ? '设置上限' : `上限 ${escapeHtml(stats.limitLabel)}`}</span>
            ${ICONS.chevronDown}
          </button>
        </div>
        <div class="cache-summary-breakdown">
          <span>完整歌曲 · ${stats.count} 首<strong>${stats.completeMb} MB</strong></span>
          ${(!stats.disabled && (stats.fragmentCount > 0 || stats.incompleteMb > 0))
            ? `<button type="button" class="cache-breakdown-btn" onclick="openCachedFragmentsDialog()" aria-label="查看临时片段曲目">
                <span class="cache-breakdown-label">临时片段${stats.fragmentCount > 0 ? ` · ${stats.fragmentCount} 首` : ''} ›</span>
                <strong>${stats.incompleteMb} MB</strong>
              </button>`
            : `<span>临时片段<strong>${stats.incompleteMb} MB</strong></span>`}
          <span>图片与歌词<strong>${stats.otherMb} MB</strong></span>
        </div>
        ${stats.unknownMb ? `<p class="cache-unknown">未识别的完整音频 · ${stats.unknownMb} MB（${clearableNonComplete > 0 ? '清理其他时保留' : '已保留，仅清空全部时移除'}）</p>` : ''}
        ${stats.disabled ? '' : `
          <div class="cache-summary-actions">
            <button type="button" class="cache-action-chip" ${clearableNonComplete > 0 ? '' : 'disabled'} onclick="requestClearNonCompleteCache()">
              清理其他 (${clearableNonComplete} MB)
            </button>
            <button type="button" class="cache-action-chip danger" ${stats.totalMb > 0 ? '' : 'disabled'} onclick="requestClearAllCache()">
              ${ICONS.trashRounded}
              <span>清空全部</span>
            </button>
          </div>
        `}
      </section>
    `;

    let listSectionHtml = '';
    if (stats.disabled) {
      listSectionHtml = `
        <div class="state-box" role="status">
          <div class="state-icon">${ICONS.storage}</div>
          <p class="state-title">音频缓存已关闭</p>
          <p class="state-desc">开启后，完整缓存的歌曲可离线播放。</p>
          <button type="button" class="btn-tonal-pill" onclick="applyCacheLimitSelection('512 MB')">开启缓存</button>
        </div>
      `;
    } else if (stats.count === 0) {
      listSectionHtml = `
        <div class="state-box" role="status">
          <div class="state-icon">${ICONS.storage}</div>
          <p class="state-title">暂无已缓存歌曲</p>
          <p class="state-desc">完整播放歌曲后会自动缓存，离线也能重听。</p>
        </div>
      `;
    } else {
      const toolbarHtml = `
        <div class="cache-sticky-bar">
          <div class="cache-toolbar">
            <button type="button" class="play-all-pill" ${items.length ? '' : 'disabled'} onclick="playCachedAudioCollection(0)">
              ${ICONS.playRounded(13)} ${hasQuery || ca.qualityFilter !== 'all' ? `播放结果 (${items.length})` : `播放全部 (${items.length})`}
            </button>
            <div class="cache-toolbar-spacer"></div>
            <button type="button" class="icon-btn cache-filter-btn" onclick="toggleCachedAudioSearch()" aria-label="筛选已缓存歌曲" aria-expanded="${ca.searchOpen}">
              ${ICONS.searchRounded(19)}
              ${hasQuery ? '<span class="cache-filter-dot" aria-hidden="true"></span>' : ''}
            </button>
            <button type="button" class="cache-sort-btn" onclick="cycleCachedAudioSort()" aria-label="切换排序">
              ${ICONS.sortLines(15)}
              <span>${sortOption.label}</span>
            </button>
          </div>
          ${ca.searchOpen ? `
            <div class="cache-search-wrap">
              ${inlineSearchBarHtml({
                id: 'cached-audio-search-input',
                value: ca.searchQuery,
                placeholder: '按歌名、歌手或专辑筛选',
                oninput: 'setCachedAudioSearchQuery(this.value)',
                onclear: 'clearCachedAudioSearchQuery()',
                ariaLabel: '筛选已缓存歌曲',
              })}
            </div>
          ` : ''}
          <div class="cache-quality-chips" role="group" aria-label="按音质筛选">
            ${QUALITY_FILTERS.map(f => `
              <button type="button" aria-pressed="${ca.qualityFilter === f.id}" class="cache-quality-chip ${ca.qualityFilter === f.id ? 'active' : ''}" onclick="setCachedAudioQualityFilter('${f.id}')">${f.label}</button>
            `).join('')}
          </div>
        </div>
      `;

      const rowsHtml = items.length
        ? items.map(({ entry, track }, index) => {
            const badge = qualityBadgeMeta(entry.quality);
            const checked = ca.selectedKeys.includes(entry.key);
            const isPlaying = track.id === state.currentTrackId;
            const rowAction = ca.manageMode
              ? `toggleCachedAudioSelect('${escapeHtml(entry.key)}')`
              : `playCachedAudioCollection(${index})`;
            return `
              <div class="cache-track-row ${isPlaying ? 'playing' : ''}" role="button" tabindex="0" ${ca.manageMode ? `aria-pressed="${checked}"` : ''} onclick="${rowAction}">
                ${ca.manageMode ? `
                  <span class="cache-checkbox ${checked ? 'checked' : ''}" aria-hidden="true">
                    ${checked ? ICONS.check : ''}
                  </span>
                ` : ''}
                ${coverHtml(track.grad, 'cache-track-cover', '', track)}
                <div class="cache-track-info">
                  <div class="cache-track-name">${escapeHtml(track.name)}</div>
                  <div class="cache-track-sub">${escapeHtml(track.artist)}${track.album ? ` · ${escapeHtml(track.album)}` : ''}</div>
                  <div class="cache-track-meta">
                    <span class="cache-quality-badge ${badge.cls}">${badge.text}</span>
                    <span>${entry.sizeMb} MB</span>
                    <span>·</span>
                    <span>${escapeHtml(track.platform)}</span>
                    <span>·</span>
                    <span>${escapeHtml(entry.lastTouchLabel)}</span>
                  </div>
                </div>
                ${ca.manageMode ? '' : `
                  <button type="button" class="icon-btn" aria-label="更多操作" onclick="event.stopPropagation(); openCachedTrackMenu('${escapeHtml(entry.key)}', this)">
                    ${ICONS.moreVert}
                  </button>
                `}
              </div>
            `;
          }).join('')
        : `
          <div class="cache-miss">
            <div>没有匹配的已缓存歌曲</div>
            <button type="button" class="btn-tonal-pill cache-miss-reset" onclick="resetCachedAudioFilters()">重置筛选</button>
          </div>
        `;

      listSectionHtml = `
        ${toolbarHtml}
        <div class="cache-list-card">${rowsHtml}</div>
      `;
    }

    bodyHtml = (ca.manageMode ? '' : summaryCardHtml) + listSectionHtml;
  }

  const selectedSet = new Set(ca.selectedKeys);
  const selectedMb = roundMb(
    ca.entries
      .filter(e => selectedSet.has(e.key))
      .reduce((sum, e) => sum + (e.sizeMb || 0), 0)
  );
  const batchBarHtml = (ca.manageMode && isDefaultView) ? `
    <div class="cache-batch-bar" role="region" aria-label="批量缓存管理">
      <div class="cache-batch-summary">
        <strong>已选 ${ca.selectedKeys.length} 首</strong>
        <span>预计释放 ${selectedMb} MB</span>
      </div>
      <button type="button" class="cache-batch-delete" ${ca.selectedKeys.length ? '' : 'disabled'} onclick="requestDeleteSelectedCachedAudio()">删除缓存</button>
    </div>
  ` : '';

  const scrollTop = el.classList.contains('managing') === ca.manageMode
    ? el.querySelector('.overlay-scroll')?.scrollTop || 0 : 0;
  el.classList.toggle('managing', ca.manageMode);
  el.innerHTML = `
    ${topBarHtml}
    <div class="overlay-scroll">
      ${bodyHtml}
      <div class="detail-scroll-spacer"></div>
    </div>
    ${batchBarHtml}
  `;
  el.querySelector('.overlay-scroll').scrollTop = scrollTop;
}

registerGlobals({
  getCachedAudioStats,
  openCachedAudioOverlay,
  closeCachedAudioOverlay,
  renderCachedAudioOverlay,
  openCacheLimitDialog,
  selectCacheLimit,
  confirmApplyCacheLimit,
  applyCacheLimitSelection,
  openCachedFragmentsDialog,
  playCachedFragmentTrack,
  deleteSingleCachedFragment,
  confirmClearFragmentsOnly,
  requestClearNonCompleteCache,
  confirmClearNonCompleteCache,
  requestClearAllCache,
  confirmClearAllCache,
  toggleCachedAudioSearch,
  setCachedAudioSearchQuery,
  clearCachedAudioSearchQuery,
  cycleCachedAudioSort,
  setCachedAudioQualityFilter,
  resetCachedAudioFilters,
  toggleCachedAudioManageMode,
  toggleCachedAudioSelect,
  toggleCachedAudioSelectAll,
  requestDeleteSelectedCachedAudio,
  confirmDeleteSelectedCachedAudio,
  deleteSingleCachedAudio,
  openCachedTrackMenu,
  playCachedAudioCollection,
});
