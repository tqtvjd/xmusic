import './local-music.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { LOCAL_TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';
import { escapeHtml } from '../../core/utils.js';

const LOCAL_SORT_OPTIONS = [
  { id: 'added', label: '最近添加' },
  { id: 'title', label: '歌曲名称' },
  { id: 'artist', label: '歌手名称' },
  { id: 'size', label: '文件大小' },
];

function getVisibleLocalTracks() {
  const lm = state.localMusic;
  if (state.viewState === 'empty' || lm.authMode === 'none' || lm.authMode === 'denied') {
    return [];
  }
  return LOCAL_TRACKS.filter(t => {
    if (lm.removedTrackIds.includes(t.id)) return false;
    if (lm.excludedFolders.includes(t.folder)) return false;
    if (lm.minDurationSec > 0 && (t.durationSec || 0) < lm.minDurationSec) return false;
    if (lm.authMode === 'mediastore') return t.sourceType === 'mediastore';
    if (lm.authMode === 'saf') return t.sourceType === 'saf';
    return true;
  });
}

function getSortedLocalTracks(tracks) {
  const list = [...tracks];
  const sortBy = state.localMusic.sortBy || 'added';
  if (sortBy === 'title') {
    list.sort((a, b) => a.name.localeCompare(b.name, 'zh-Hans-CN'));
  } else if (sortBy === 'artist') {
    list.sort((a, b) => a.artist.localeCompare(b.artist, 'zh-Hans-CN'));
  } else if (sortBy === 'size') {
    list.sort((a, b) => (b.sizeBytes || 0) - (a.sizeBytes || 0));
  } else {
    list.sort((a, b) => (b.addedAt || 0) - (a.addedAt || 0));
  }
  return list;
}

function filterLocalTracks(tracks, query) {
  const q = (query || '').trim().toLowerCase();
  if (!q) return tracks;
  return tracks.filter(t =>
    (t.name || '').toLowerCase().includes(q)
    || (t.artist || '').toLowerCase().includes(q)
    || (t.album || '').toLowerCase().includes(q)
    || (t.folder || '').toLowerCase().includes(q)
  );
}

function buildLocalGroups(tracks, mode) {
  const map = new Map();
  tracks.forEach(t => {
    let key = '';
    let title = '';
    let sub = '';
    let sourceType = t.sourceType;
    if (mode === 'folders') {
      key = t.folder || '/Music';
      const parts = key.split('/').filter(Boolean);
      title = parts[parts.length - 1] || key;
      sub = key;
    } else if (mode === 'artists') {
      key = t.artist;
      title = t.artist;
      sub = `${t.platform}`;
    } else {
      key = t.album;
      title = t.album;
      sub = t.artist;
    }
    const existing = map.get(key);
    if (existing) {
      existing.tracks.push(t);
    } else {
      map.set(key, { key, title, sub, sourceType, tracks: [t] });
    }
  });
  return Array.from(map.values());
}

function renderLocalSummaryText() {
  const lm = state.localMusic;
  const safCount = lm.safFolders.length;
  if (lm.authMode === 'both') {
    return safCount > 0 ? `MediaStore + ${safCount} 个 SAF 文件夹` : 'MediaStore 设备音频库';
  }
  if (lm.authMode === 'mediastore') return 'MediaStore 设备音频库';
  if (lm.authMode === 'saf') return `已授权 ${safCount} 个 SAF 文件夹`;
  return '未授权扫描';
}

function renderLocalAuthGuide(isDenied) {
  return `
    <div class="local-auth-card">
      <div class="local-auth-icon">${ICONS.localMusic(28)}</div>
      <h3>${isDenied ? '未获得音频访问权限' : '导入本地音乐'}</h3>
      <p>${isDenied
        ? '系统音频读取权限已被拒绝。你可以重新开启设备音频权限，或无需全局权限直接选择特定音乐文件夹。'
        : '支持扫描设备全部音频，也可仅授权指定文件夹，与在线歌曲自由混排播放与收藏。'}</p>
      <div class="local-auth-actions">
        ${isDenied ? `
          <button type="button" class="btn-primary-pill" onclick="grantLocalMediaStore()">重新授权设备音频库</button>
          <button type="button" class="btn-tonal-pill" onclick="grantLocalSafFolder()">改用选择文件夹（SAF）</button>
        ` : `
          <button type="button" class="btn-primary-pill" onclick="grantLocalMediaStore()">扫描设备音乐（MediaStore）</button>
          <button type="button" class="btn-tonal-pill" onclick="grantLocalSafFolder()">仅选择指定文件夹（SAF）</button>
        `}
      </div>
      <div class="local-auth-footnote">默认自动过滤 30 秒以下提示音与通话录音，支持同名 .lrc 与内嵌歌词</div>
    </div>
  `;
}

function renderLocalMusicOverlay() {
  const el = document.getElementById('overlay-local-music');
  if (!el) return;
  el.classList.toggle('active', state.showLocalMusicOverlay);
  if (!state.showLocalMusicOverlay) return;

  const lm = state.localMusic;
  const allTracks = getVisibleLocalTracks();
  const missingTracks = lm.includeMissingDemo
    ? allTracks.filter(t => t.missingDemo)
    : [];
  const canShowLibrary = lm.authMode !== 'none' && lm.authMode !== 'denied';

  let bodyHtml = '';
  if (state.viewState === 'loading') {
    bodyHtml = renderSkeletonRows(6);
  } else if (state.viewState === 'error') {
    bodyHtml = `
      <div class="state-box" role="status">
        <div class="state-icon">${ICONS.warningTriangle(26)}</div>
        <p class="state-title">本地媒体库读取失败</p>
        <p class="state-desc">请检查存储权限或重新扫描本地音频。</p>
        <button type="button" class="btn-tonal-pill" onclick="triggerLocalRescan()">重新扫描</button>
      </div>
    `;
  } else if (!canShowLibrary) {
    bodyHtml = renderLocalAuthGuide(lm.authMode === 'denied');
  } else {
    const summaryHtml = `
      <div class="local-summary-bar">
        <div class="local-summary-meta">
          <strong>${allTracks.length} 首本地歌曲 · ${escapeHtml(renderLocalSummaryText())}</strong>
          <span>${lm.scanning ? '正在扫描本地音频…' : `上次更新：${lm.lastScanLabel}`}</span>
        </div>
        ${lm.authMode === 'saf'
          ? `<button type="button" class="local-summary-action" onclick="grantLocalMediaStore()">开启全库扫描</button>`
          : `<button type="button" class="local-summary-action" onclick="openLocalScanSettingsDialog()">管理目录</button>`}
      </div>
    `;

    const missingBannerHtml = missingTracks.length ? `
      <div class="local-missing-banner" role="status">
        <span>发现 ${missingTracks.length} 首本地文件已失效</span>
        <button type="button" onclick="cleanupMissingLocalTracks()">一键清理</button>
      </div>
    ` : '';

    const tabsHtml = `
      <div class="local-tabs" role="tablist" aria-label="本地音乐视图">
        ${[
          { id: 'tracks', label: '全部歌曲' },
          { id: 'folders', label: '文件夹' },
          { id: 'artists', label: '歌手' },
          { id: 'albums', label: '专辑' },
        ].map(tab => `
          <button type="button" role="tab" aria-selected="${lm.activeTab === tab.id}"
            class="local-tab ${lm.activeTab === tab.id ? 'active' : ''}"
            onclick="setLocalMusicTab('${tab.id}')">${tab.label}</button>
        `).join('')}
      </div>
    `;

    let contentHtml = '';
    if (!allTracks.length) {
      contentHtml = `
        <div class="state-box" role="status">
          <div class="state-icon">${ICONS.localMusic(28)}</div>
          <p class="state-title">暂无符合条件的本地歌曲</p>
          <p class="state-desc">可调整最小时长过滤或通过 SAF 添加更多音乐文件夹。</p>
          <button type="button" class="btn-tonal-pill" onclick="openLocalScanSettingsDialog()">调整扫描设置</button>
        </div>
      `;
    } else if (lm.activeTab === 'tracks') {
      const sorted = getSortedLocalTracks(allTracks);
      const filtered = filterLocalTracks(sorted, lm.searchQuery);
      const playableIds = filtered.filter(t => !(t.missingDemo && lm.includeMissingDemo)).map(t => t.id);
      const sortOption = LOCAL_SORT_OPTIONS.find(o => o.id === lm.sortBy) || LOCAL_SORT_OPTIONS[0];
      const hasQuery = Boolean(lm.searchQuery.trim());
      contentHtml = `
        <div class="local-sticky-bar">
          <div class="local-toolbar">
            <button type="button" class="play-all-pill" ${playableIds.length ? '' : 'disabled'}
              onclick="playLocalCollection()">
              ${ICONS.playRounded(13)} ${hasQuery ? '播放结果' : '播放全部'}
            </button>
            <div class="local-toolbar-spacer"></div>
            <button type="button" class="icon-btn local-filter-btn"
              onclick="toggleLocalSearch()" aria-label="筛选本地歌曲" aria-expanded="${lm.searchOpen}">
              ${ICONS.searchRounded(19)}
              ${hasQuery ? '<span class="local-filter-dot" aria-hidden="true"></span>' : ''}
            </button>
            <button type="button" class="local-sort-btn" onclick="cycleLocalSort()" aria-label="切换排序">
              ${ICONS.sortLines(15)}
              <span>${sortOption.label}</span>
            </button>
          </div>
          ${lm.searchOpen ? `
            <div class="local-search-wrap">
              ${inlineSearchBarHtml({
                id: 'local-music-search-input',
                value: lm.searchQuery,
                placeholder: '按歌名、歌手、专辑或文件夹筛选',
                onInput: 'setLocalSearchQuery(this.value)',
                onClear: 'clearLocalSearchQuery()',
              })}
            </div>
          ` : ''}
        </div>
        <div class="local-list-card">
          ${filtered.length
            ? filtered.map((t, i) => trackRowHtml(t, i, true, false, '', { showPlatformCorner: true })).join('')
            : '<p class="local-miss">没有匹配的本地歌曲，试试其他关键词</p>'}
        </div>
      `;
    } else {
      const groups = buildLocalGroups(allTracks, lm.activeTab);
      const selectedGroup = lm.selectedGroupKey
        ? groups.find(g => g.key === lm.selectedGroupKey)
        : null;

      if (selectedGroup) {
        const playableIds = selectedGroup.tracks
          .filter(t => !(t.missingDemo && lm.includeMissingDemo))
          .map(t => t.id);
        contentHtml = `
          <div class="local-sub-breadcrumb">
            <button type="button" class="icon-btn" onclick="selectLocalGroup(null)" aria-label="返回分组列表">
              ${ICONS.backRounded}
            </button>
            <div class="local-sub-breadcrumb-meta">
              <strong>${escapeHtml(selectedGroup.title)}</strong>
              <small>${escapeHtml(selectedGroup.sub)} · ${selectedGroup.tracks.length} 首</small>
            </div>
            <button type="button" class="play-all-pill" ${playableIds.length ? '' : 'disabled'}
              onclick="playCollection(${JSON.stringify(playableIds).replace(/"/g, '&quot;')})">
              ${ICONS.playRounded(13)} 播放本组
            </button>
          </div>
          <div class="local-list-card">
            ${selectedGroup.tracks.map((t, i) => trackRowHtml(t, i, true, false, '', { showPlatformCorner: true })).join('')}
          </div>
        `;
      } else {
        const groupIcon = lm.activeTab === 'folders'
          ? ICONS.folder(20)
          : lm.activeTab === 'artists'
            ? ICONS.artistAction
            : ICONS.albumAction;
        contentHtml = `
          <div class="local-list-card">
            ${groups.map(g => {
              const ids = g.tracks.filter(t => !(t.missingDemo && lm.includeMissingDemo)).map(t => t.id);
              const badgeHtml = lm.activeTab === 'folders'
                ? `<span class="local-source-tag ${g.sourceType === 'saf' ? 'saf' : ''}">${g.sourceType === 'saf' ? 'SAF' : '系统库'}</span>`
                : '';
              return `
                <div class="local-group-row" role="button" tabindex="0" onclick="selectLocalGroup('${escapeHtml(g.key).replace(/'/g, "\\'")}')">
                  <div class="local-group-icon">${groupIcon}</div>
                  <div class="local-group-meta">
                    <div class="local-group-title-row">
                      <span class="local-group-title">${escapeHtml(g.title)}</span>
                      ${badgeHtml}
                    </div>
                    <div class="local-group-sub">${escapeHtml(g.sub)} · ${g.tracks.length} 首</div>
                  </div>
                  <button type="button" class="local-group-play" aria-label="播放 ${escapeHtml(g.title)}"
                    onclick="event.stopPropagation(); playCollection(${JSON.stringify(ids).replace(/"/g, '&quot;')})">
                    ${ICONS.playRounded(14)}
                  </button>
                </div>
              `;
            }).join('')}
          </div>
        `;
      }
    }

    bodyHtml = summaryHtml + missingBannerHtml + tabsHtml + contentHtml;
  }

  el.innerHTML = `
    <div class="top-nav-bar">
      <button type="button" class="icon-btn" onclick="closeLocalMusicOverlay()" aria-label="返回我的">${ICONS.backRounded}</button>
      <h2 class="local-title">本地音乐</h2>
      <button type="button" class="icon-btn local-scan-btn ${lm.scanning ? 'is-scanning' : ''}"
        onclick="triggerLocalRescan()" aria-label="重新扫描" title="重新扫描">${ICONS.refreshScan(20)}</button>
      <button type="button" class="icon-btn"
        onclick="openLocalScanSettingsDialog()" aria-label="扫描设置" title="扫描设置">${ICONS.sliders(20)}</button>
    </div>
    <div class="overlay-scroll">
      ${bodyHtml}
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
}

function openLocalMusicOverlay() {
  state.showLocalMusicOverlay = true;
  syncChromeVisibility();
  renderLocalMusicOverlay();
}

function closeLocalMusicOverlay() {
  state.showLocalMusicOverlay = false;
  syncChromeVisibility();
  renderLocalMusicOverlay();
}

function setLocalMusicTab(tab) {
  state.localMusic.activeTab = tab;
  state.localMusic.selectedGroupKey = null;
  renderLocalMusicOverlay();
}

function selectLocalGroup(key) {
  state.localMusic.selectedGroupKey = key;
  renderLocalMusicOverlay();
}

function toggleLocalSearch() {
  state.localMusic.searchOpen = !state.localMusic.searchOpen;
  renderLocalMusicOverlay();
  if (state.localMusic.searchOpen) {
    document.getElementById('local-music-search-input')?.focus();
  }
}

function setLocalSearchQuery(val) {
  state.localMusic.searchQuery = val;
  renderLocalMusicOverlay();
  const input = document.getElementById('local-music-search-input');
  if (input) {
    input.focus();
    const len = input.value.length;
    input.setSelectionRange(len, len);
  }
}

function clearLocalSearchQuery() {
  state.localMusic.searchQuery = '';
  renderLocalMusicOverlay();
  document.getElementById('local-music-search-input')?.focus();
}

function cycleLocalSort() {
  const idx = LOCAL_SORT_OPTIONS.findIndex(o => o.id === state.localMusic.sortBy);
  const next = LOCAL_SORT_OPTIONS[(idx + 1) % LOCAL_SORT_OPTIONS.length];
  state.localMusic.sortBy = next.id;
  renderLocalMusicOverlay();
  showProtoToast(`已按${next.label}排序`);
}

function playLocalCollection() {
  const tracks = filterLocalTracks(getSortedLocalTracks(getVisibleLocalTracks()), state.localMusic.searchQuery)
    .filter(t => !(t.missingDemo && state.localMusic.includeMissingDemo));
  if (tracks.length) playCollection(tracks.map(t => t.id));
}

function triggerLocalRescan() {
  if (state.localMusic.authMode === 'none' || state.localMusic.authMode === 'denied') {
    showProtoToast('请先授权设备音频或选择音乐文件夹');
    return;
  }
  state.localMusic.scanning = true;
  renderLocalMusicOverlay();
  setTimeout(() => {
    state.localMusic.scanning = false;
    state.localMusic.lastScanLabel = '刚刚扫描';
    renderAll();
    showProtoToast(`扫描完成，共 ${getVisibleLocalTracks().length} 首本地歌曲`);
  }, 550);
}

function grantLocalMediaStore() {
  const lm = state.localMusic;
  lm.authMode = lm.authMode === 'saf' || lm.authMode === 'both' ? 'both' : 'mediastore';
  triggerLocalRescan();
}

function grantLocalSafFolder() {
  const lm = state.localMusic;
  if (!lm.safFolders.length) {
    lm.safFolders.push({ id: 'saf_1', name: 'CloudMusic', path: '/Download/CloudMusic', count: 3 });
  }
  lm.authMode = lm.authMode === 'mediastore' || lm.authMode === 'both' ? 'both' : 'saf';
  triggerLocalRescan();
}

function cleanupMissingLocalTracks() {
  const lm = state.localMusic;
  const missingIds = LOCAL_TRACKS.filter(t => t.missingDemo).map(t => t.id);
  lm.removedTrackIds = Array.from(new Set([...lm.removedTrackIds, ...missingIds]));
  lm.includeMissingDemo = false;
  renderAll();
  showProtoToast(`已清理 ${missingIds.length} 首失效记录`);
}

let draftScanSettings = null;

function openLocalScanSettingsDialog() {
  const lm = state.localMusic;
  draftScanSettings = {
    mediaStoreEnabled: lm.authMode === 'mediastore' || lm.authMode === 'both',
    minDurationSec: lm.minDurationSec,
    hideSystemDirs: lm.hideSystemDirs,
    safFolders: lm.safFolders.map(f => ({ ...f })),
  };
  renderLocalScanSettingsDialog();
}

function renderLocalScanSettingsDialog() {
  const card = document.getElementById('dialog-card');
  if (!card || !draftScanSettings) return;
  const d = draftScanSettings;
  card.innerHTML = `
    <div class="local-settings-dialog">
      <h3>本地扫描设置</h3>
      <p class="local-dialog-desc">配置 MediaStore 与 SAF 双轨扫描来源及短音频过滤规则。</p>

      <div class="local-dialog-section">
        <div class="local-dialog-label">扫描来源（双轨）</div>
        <label class="local-dialog-row">
          <div class="local-dialog-row-meta">
            <strong>MediaStore 设备音频库</strong>
            <small>自动发现设备内的音乐文件</small>
          </div>
          <input type="checkbox" ${d.mediaStoreEnabled ? 'checked' : ''}
            onchange="toggleDraftMediaStore(this.checked)" />
        </label>
        <div class="local-saf-list">
          ${d.safFolders.map(f => `
            <div class="local-saf-item">
              <div class="local-saf-item-meta">
                <strong>${escapeHtml(f.name)} (SAF)</strong>
                <span>${escapeHtml(f.path)}</span>
              </div>
              <button type="button" class="local-saf-remove" onclick="removeDraftSafFolder('${f.id}')">移除</button>
            </div>
          `).join('')}
        </div>
        <button type="button" class="local-add-saf-btn" onclick="addDraftSafFolder()">+ 添加文件夹（SAF 授权）</button>
      </div>

      <div class="local-dialog-section">
        <div class="local-dialog-label">过滤规则</div>
        <div class="local-duration-pills">
          ${[
            { sec: 0, label: '不限制时长' },
            { sec: 30, label: '忽略 < 30秒' },
            { sec: 60, label: '忽略 < 60秒' },
          ].map(opt => `
            <button type="button" class="local-duration-pill ${d.minDurationSec === opt.sec ? 'active' : ''}"
              onclick="setDraftMinDuration(${opt.sec})">${opt.label}</button>
          `).join('')}
        </div>
        <label class="local-dialog-row">
          <div class="local-dialog-row-meta">
            <strong>隐藏系统提示音与通话录音</strong>
            <small>跳过 Notifications、Recordings 等系统目录</small>
          </div>
          <input type="checkbox" ${d.hideSystemDirs ? 'checked' : ''}
            onchange="toggleDraftHideSystem(this.checked)" />
        </label>
      </div>

      <div class="settings-dialog-actions">
        <button type="button" class="btn-tonal-pill" onclick="closeDialog()">取消</button>
        <button type="button" class="btn-primary-pill" style="height:40px;" onclick="applyDraftScanSettings()">保存并重新扫描</button>
      </div>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

function toggleDraftMediaStore(checked) {
  if (draftScanSettings) draftScanSettings.mediaStoreEnabled = Boolean(checked);
}

function setDraftMinDuration(sec) {
  if (!draftScanSettings) return;
  draftScanSettings.minDurationSec = sec;
  renderLocalScanSettingsDialog();
}

function toggleDraftHideSystem(checked) {
  if (draftScanSettings) draftScanSettings.hideSystemDirs = Boolean(checked);
}

function removeDraftSafFolder(id) {
  if (!draftScanSettings) return;
  draftScanSettings.safFolders = draftScanSettings.safFolders.filter(f => f.id !== id);
  renderLocalScanSettingsDialog();
}

function addDraftSafFolder() {
  if (!draftScanSettings) return;
  const idx = draftScanSettings.safFolders.length + 1;
  draftScanSettings.safFolders.push({
    id: `saf_${Date.now()}`,
    name: idx === 1 ? 'CloudMusic' : `HiFiMusic_${idx}`,
    path: idx === 1 ? '/Download/CloudMusic' : `/Documents/HiFiMusic_${idx}`,
    count: 2,
  });
  renderLocalScanSettingsDialog();
}

function applyDraftScanSettings() {
  if (!draftScanSettings) return;
  const lm = state.localMusic;
  const hasMs = draftScanSettings.mediaStoreEnabled;
  const hasSaf = draftScanSettings.safFolders.length > 0;
  lm.safFolders = draftScanSettings.safFolders.map(f => ({ ...f }));
  lm.minDurationSec = draftScanSettings.minDurationSec;
  lm.hideSystemDirs = draftScanSettings.hideSystemDirs;
  lm.authMode = hasMs && hasSaf ? 'both' : hasMs ? 'mediastore' : hasSaf ? 'saf' : 'none';
  closeDialog();
  if (lm.authMode === 'none') {
    renderAll();
    showProtoToast('已关闭所有本地扫描来源');
  } else {
    triggerLocalRescan();
  }
}

function openLocalTrackInfoDialog(trackId) {
  const t = findTrackById(trackId);
  if (!t) return;
  const card = document.getElementById('dialog-card');
  if (!card) return;
  const lyricStatus = t.hasSidecarLyric && t.embeddedLyric
    ? '同名 .lrc + 内嵌歌词'
    : t.hasSidecarLyric
      ? '同名 .lrc 文件'
      : t.embeddedLyric
        ? '音频内嵌歌词'
        : '暂无本地歌词';
  card.innerHTML = `
    <div class="local-info-dialog">
      <h3>本地文件信息</h3>
      <div class="local-info-grid">
        <div class="local-info-item"><span>文件名</span><strong>${escapeHtml(t.fileName || t.name)}</strong></div>
        <div class="local-info-item"><span>所在目录</span><strong>${escapeHtml(t.folder || '/Music')}</strong></div>
        <div class="local-info-item"><span>授权方式</span><strong>${t.sourceType === 'saf' ? 'SAF 目录授权' : 'MediaStore 设备库'}</strong></div>
        <div class="local-info-item"><span>音质格式</span><strong>${escapeHtml(t.format || t.quality)}</strong></div>
        <div class="local-info-item"><span>文件大小</span><strong>${escapeHtml(t.fileSize || '未知')}</strong></div>
        <div class="local-info-item"><span>本地歌词</span><strong>${lyricStatus}</strong></div>
      </div>
      <div class="settings-dialog-actions">
        <button type="button" class="btn-primary-pill" style="height:40px;" onclick="closeDialog()">知道了</button>
      </div>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

function previewLocalMusicScenario(scenario) {
  const lm = state.localMusic;
  lm.removedTrackIds = [];
  lm.includeMissingDemo = false;
  lm.searchQuery = '';
  lm.selectedGroupKey = null;
  lm.activeTab = 'tracks';
  if (scenario === 'none') {
    lm.authMode = 'none';
  } else if (scenario === 'denied') {
    lm.authMode = 'denied';
  } else if (scenario === 'saf') {
    lm.authMode = 'saf';
  } else if (scenario === 'missing') {
    lm.authMode = 'both';
    lm.includeMissingDemo = true;
  } else {
    lm.authMode = 'both';
  }
  jumpTo('local-music');
  if (scenario === 'settings') {
    openLocalScanSettingsDialog();
  }
}

registerGlobals({
  getVisibleLocalTracks,
  renderLocalMusicOverlay,
  openLocalMusicOverlay,
  closeLocalMusicOverlay,
  setLocalMusicTab,
  selectLocalGroup,
  toggleLocalSearch,
  setLocalSearchQuery,
  clearLocalSearchQuery,
  cycleLocalSort,
  playLocalCollection,
  triggerLocalRescan,
  grantLocalMediaStore,
  grantLocalSafFolder,
  cleanupMissingLocalTracks,
  openLocalScanSettingsDialog,
  toggleDraftMediaStore,
  setDraftMinDuration,
  toggleDraftHideSystem,
  removeDraftSafFolder,
  addDraftSafFolder,
  applyDraftScanSettings,
  openLocalTrackInfoDialog,
  previewLocalMusicScenario,
});

export {
  getVisibleLocalTracks,
  renderLocalMusicOverlay,
  openLocalMusicOverlay,
  closeLocalMusicOverlay,
  openLocalTrackInfoDialog,
  previewLocalMusicScenario,
};
