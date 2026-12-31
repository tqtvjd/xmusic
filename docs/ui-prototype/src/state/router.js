import { registerGlobals } from '../core/registry.js';
import { SOURCES } from './mock/tracks.js';
import { state } from './store.js';
import { syncPlayerDock } from '../pages/player/dock-panel.js';

// 只跟踪首页纵向滚动。过滤轻微抖动，精简模式沿用用户选定的固定尺寸。
const dockHost = document.getElementById('phone');
for (const screen of dockHost.querySelectorAll('#screen-playlist,#screen-leaderboard,#screen-mine')) {
  let pivot = 0;
  screen.addEventListener('scroll', () => {
    const top = Math.max(0, screen.scrollTop);
    if (!screen.classList.contains('active')) { pivot = top; return; }
    if (top < 36 || top < pivot - 10) dockHost.classList.remove('dock-condensed');
    else if (top > pivot + 24) dockHost.classList.add('dock-condensed');
    else return;
    pivot = top;
  }, { passive:true });
}

function switchTab(tab) {
  dockHost.classList.remove('dock-condensed','dock-expanded');
  if (tab === 'search') {
    renderSearch();
    openGlobalSearch(state.showSearchHistory);
    return;
  }
  globalThis.closeGalleryOverlay?.();
  if (getSearchOrigin()) closeGlobalSearch();
  closeBoardSheet();
  const enteringMine = tab === 'mine' && state.tab !== tab;
  state.tab = tab;
  state.selectedDetailPlaylist = null;
  state.selectedArtistDetail = null;
  state.selectedAlbumDetail = null;
  state.detailBackStack = [];
  state.playerOrigin = null;
  globalThis.closeArtistPickerSheet?.();
  state.showFavoritesOverlay = false;
  state.showHistoryOverlay = false;
  state.showLocalMusicOverlay = false;
  state.showCachedAudioOverlay = false;
  state.showSettingsOverlay = false;
  state.showDisplayOverlay = false;
  state.showSkinOverlay = false;
  state.showBgProtectionOverlay = false;
  state.showAudioEffectsOverlay = false;
  state.showSourceOverlay = false;
  state.showLocalBackupOverlay = false;
  closeSwitchSourceDialog();
  closeImportPlaylistDialog();
  state.showWebDavOverlay = false;
  state.webDavPasswordVisible = false;
  closeFullPlayer(true);
  closeQueueSheet();
  globalThis.closeCommentSheet?.();
  document.querySelectorAll('.screen').forEach(s => s.classList.remove('active', 'search-origin'));
  document.getElementById('screen-' + tab).classList.add('active');
  document.querySelectorAll('.nav-tab').forEach(n => {
    const active = n.dataset.tab === tab;
    n.classList.toggle('active', active);
    if (active) n.setAttribute('aria-current', 'page');
    else n.removeAttribute('aria-current');
  });
  renderAll();
  // 仅切入“我的”时播放，收藏或播放数据刷新时保持内容静止。
  if (enteringMine) document.querySelector('#screen-mine > .mine-content').classList.add('tab-content-anim');
}

function setSourceDemo(mode) {
  if (document.querySelector('#dialog-scrim.active .source-diagnostics')) closeDialog();
  sourceHealthChecks.clear();
  sourceRuntimeReports.clear();
  state.sourceImported = mode !== 'none';
  state.sourceLoading = mode === 'loading';
  state.sourceInitFailed = mode === 'failed';
  SOURCES.forEach((source, index) => { source.active = index === 0; });
  const activeSource = SOURCES.find(source => source.active);
  if (activeSource && state.sourceImported) sourceRuntimeReports.set(activeSource.id, sampleSourceRuntime(mode));
  setPlaybackError(null);
  state.isPlaying = false;
  if (!state.sourceImported) {
    state.firstLaunchVisible = false;
    state.agreementRejected = false;
  }
  document.querySelectorAll('[data-ctrl="source"]').forEach(b => b.classList.toggle('active', b.dataset.val === mode));
  renderAll();
}

/* 控制台 & 显示设置联动 */
function setAppearanceMode(mode) {
  state.appearanceMode = mode;
  applyThemeTokens();
  renderDisplayOverlay();
}
function setTheme(mode) {
  state.appearanceMode = mode;
  state.themeMode = mode;
  applyThemeTokens();
  renderDisplayOverlay();
}
function setThemePreset(preset) {
  if (state.skinId !== 'default') return;
  state.dynamicColor = false;
  state.themePreset = preset;
  applyThemeTokens();
  renderAll();
}
function toggleDynamicColor() {
  if (state.skinId !== 'default') return;
  state.dynamicColor = !state.dynamicColor;
  applyThemeTokens();
  renderAll();
}
function setPlaylistCols(cols) {
  state.playlistCols = cols;
  document.querySelectorAll('[data-ctrl="cols"]').forEach(b => b.classList.toggle('active', Number(b.dataset.val) === cols));
  renderAll();
}
function syncChromeVisibility(routeMs) {
  const phone = document.getElementById('phone');
  const galleryActive = Boolean(document.getElementById('overlay-gallery')?.classList.contains('active'));
  const hasOverlay = Boolean(
    state.selectedDetailPlaylist ||
    state.selectedArtistDetail ||
    state.selectedAlbumDetail ||
    state.showFavoritesOverlay ||
    state.showHistoryOverlay ||
    state.showLocalMusicOverlay ||
    state.showCachedAudioOverlay ||
    state.showSettingsOverlay ||
    state.showDisplayOverlay ||
    state.showBgProtectionOverlay ||
    state.showAudioEffectsOverlay ||
    state.showSourceOverlay ||
    state.showWebDavOverlay ||
    state.showLocalBackupOverlay ||
    state.showAgreementOverlay ||
    state.firstLaunchVisible ||
    galleryActive
  );
  phone.querySelectorAll('.screen').forEach(screen => { screen.inert = hasOverlay; });
  const child = Boolean(state.playerOrigin);
  phone.classList.toggle('player-child', child);
  if (state.isFullPlayerOpen) {
    document.getElementById('full-player').inert = child;
  }
  for (const overlay of phone.querySelectorAll('#overlay-album-detail, #overlay-artist-detail')) {
    overlay.inert = state.isFullPlayerOpen && !child;
  }
  const miniVisible = state.showMiniBar && !child &&
    !state.selectedArtistDetail && !state.selectedAlbumDetail &&
    !document.activeElement?.matches('#screen-search input') &&
    (!state.showSettingsOverlay || state.showCachedAudioOverlay) &&
    !state.showDisplayOverlay &&
    !state.showBgProtectionOverlay &&
    !state.showAudioEffectsOverlay &&
    !state.showSourceOverlay &&
    !state.showWebDavOverlay &&
    !state.showLocalBackupOverlay &&
    !state.showAgreementOverlay &&
    !state.firstLaunchVisible &&
    !galleryActive;
  const showTabs = !hasOverlay && !getSearchOrigin();
  // 只在实际切换页面时更新时长，异步渲染、换肤或输入框失焦不改变当前转场。
  const tabsChanged = !phone.classList.contains('nav-hidden') !== showTabs;
  if (Number.isFinite(routeMs) || tabsChanged) {
    phone.style.setProperty('--route-time', Number.isFinite(routeMs) ? routeMs + 'ms' : '280ms');
  }
  syncPlayerDock({
    showTabs,
    showPlayer: miniVisible,
    compactNav: state.compactNav
  });

  const navBtn = document.getElementById('ctrl-compact-nav-btn');
  if (navBtn) {
    navBtn.classList.toggle('active', state.compactNav);
    navBtn.textContent = state.compactNav ? '精简导航：开' : '精简导航：关';
  }
}

function toggleCompactNav() {
  state.compactNav = !state.compactNav;
  renderAll();
}

function toggleOriginalPlatformName() {
  state.showOriginalPlatformName = !state.showOriginalPlatformName;
  renderAll();
}

function setMiniBar(force, btn) {
  state.showMiniBar = typeof force === 'boolean' ? force : !state.showMiniBar;
  syncChromeVisibility();
  if (btn) {
    btn.classList.toggle('active', state.showMiniBar);
    btn.textContent = state.showMiniBar ? '迷你条：开' : '迷你条：关';
    btn.onclick = () => setMiniBar(!state.showMiniBar, btn);
  }
}
function setViewState(vs, btn) {
  state.viewState = vs;
  state.lyricStatus = ['loading','error'].includes(vs) ? vs : 'normal';
  closeSwitchSourceDialog();
  Object.values(resultFeedback).forEach(result => {
    result.issue = null;
    clearTimeout(result.timer);
    result.status = vs === 'long' ? 'normal' : vs;
  });
  document.querySelectorAll('[data-ctrl="state"]').forEach(b => b.classList.remove('active'));
  if (btn) btn.classList.add('active');
  renderAll();
  if (globalThis.isCommentSheetOpen?.()) globalThis.renderCommentSheet?.();
}
function reviewPage(target) {
  document.getElementById('proto-toast')?.classList.remove('show');
  closeTrackMoreSheet();
  closeFavoriteCategoryPicker();
  closeTagSheet();
  closePlatformSheet();
  closeLyricOffsetPopup();
  closeLyricAlignment();
  if (!state.sourceImported && SOURCES.length) setSourceDemo('ok');
  if (target === 'queue' || target === 'player-cover') switchTab('mine');
  jumpTo(target);
}

function jumpTo(target) {
  closeDialog();
  globalThis.closeGalleryOverlay?.();
  if (target !== 'agreement') {
    // 原型控制台便捷跳转：离开首启协议页时不再阻断浏览。
    state.firstLaunchVisible = false;
    renderFirstLaunch();
    syncChromeVisibility();
  }
  if (target === 'playlist' || target === 'leaderboard' || target === 'search' || target === 'mine') {
    switchTab(target);
  } else if (target === 'detail') {
    switchTab('playlist');
    openDetail('1');
  } else if (target === 'favorites') {
    switchTab('mine');
    openFavoritesOverlay();
  } else if (target === 'history') {
    switchTab('mine');
    openHistoryOverlay();
  } else if (target === 'local-music') {
    switchTab('mine');
    openLocalMusicOverlay();
  } else if (target === 'cached-audio') {
    switchTab('mine');
    openCachedAudioOverlay('mine');
  } else if (target === 'settings') {
    switchTab('mine');
    openSettingsOverlay();
  } else if (target === 'skins') {
    switchTab('mine');
    openSettingsOverlay();
    openSkinOverlay();
  } else if (target === 'display') {
    switchTab('mine');
    openSettingsOverlay();
    openDisplayOverlay();
  } else if (target === 'bg-protection') {
    switchTab('mine');
    openSettingsOverlay();
    openBgProtectionOverlay();
  } else if (target === 'audio-effects') {
    switchTab('mine');
    openSettingsOverlay();
    openAudioEffectsOverlay(false);
  } else if (target === 'source') {
    switchTab('mine');
    openSettingsOverlay();
    openSourceOverlay();
  } else if (target === 'backup') {
    switchTab('mine');
    openSettingsOverlay();
    openLocalBackupOverlay();
  } else if (target === 'webdav') {
    switchTab('mine');
    openSettingsOverlay();
    openWebDavOverlay();
  } else if (target === 'agreement') {
    state.firstLaunchVisible = true;
    state.agreementRejected = false;
    syncChromeVisibility();
    renderFirstLaunch();
  } else if (target === 'agreement-doc') {
    switchTab('mine');
    openSettingsOverlay();
    openAgreementOverlay();
  } else if (target === 'player-cover') {
    closeQueueSheet();
    openFullPlayer(false);
  } else if (target === 'player-lyrics') {
    closeQueueSheet();
    openFullPlayer(true);
  } else if (target === 'comments') {
    closeQueueSheet();
    openFullPlayer(false, true);
    globalThis.openCommentSheet?.();
  } else if (target === 'queue') {
    closeFullPlayer(true);
    openQueueSheet();
  }
}

function renderAll() {
  syncChromeVisibility();
  renderLogoShowcase();
  renderPlaylist();
  renderLeaderboard();
  renderSearch();
  document.getElementById('fp-sleep-timer').innerHTML = '<svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.05" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="13.9" r="8.5"/><path d="M12 8.5V13.9H15.6M2.8 7 6 3.8M18 3.8 21.2 7"/></svg>';
  renderMine();
  renderFavoritesOverlay();
  renderHistoryOverlay();
  globalThis.renderLocalMusicOverlay?.();
  globalThis.renderCachedAudioOverlay?.();
  renderSettings();
  if (state.selectedDetailPlaylist && state.isFullPlayerOpen) updateDetailBody();
  else renderDetail();
  globalThis.renderArtistDetail?.();
  globalThis.renderAlbumDetail?.();
  renderSkinOverlay();
  renderDisplayOverlay();
  renderBackgroundProtectionOverlay();
  renderAudioEffectsOverlay();
  renderSourceOverlay();
  renderWebDavOverlay();
  renderLocalBackupOverlay();
  renderAgreementOverlay();
  renderFirstLaunch();
  renderNetworkStatusBanner();
  renderMiniAndFullPlayer();
  renderLyricOffsetConsole();
}

applyThemeTokens();
const previewParams = new URLSearchParams(location.search);
if (previewParams.get('categoryIcons') !== '0') document.documentElement.classList.add('category-icons');
if (previewParams.get('categoryIcons') !== '0' && previewParams.get('tagName') !== '0') {
  document.documentElement.classList.add('tag-name-preview');
  if (previewParams.get('tagClear') !== '0') document.documentElement.classList.add('tag-clear-preview');
}
if (previewParams.get('preview') === 'discover') {
  document.documentElement.classList.add('discover-preview');
  const sampleTag = previewParams.get('sampleTag');
  if (['华语', '经典老歌'].includes(sampleTag)) state.playlistTag = sampleTag;
  state.firstLaunchVisible = false;
  setPlaylistCols(3);
  setSourceDemo('ok');
  try {
    if (localStorage.getItem(searchHistoryKey) === null) {
      setSearchHistory(['周杰伦', '晴天', '陈奕迅', '七里香'].map(keyword => ({ keyword, platform:'聚合搜索' })));
    }
  } catch { /* 禁用本地存储时仅使用本次会话的历史。 */ }
}
if (['mine', 'mine-empty'].includes(previewParams.get('preview'))) {
  state.firstLaunchVisible = false;
  if (previewParams.get('preview') === 'mine-empty') state.historyIds = [];
  switchTab('mine');
}
const isBackgroundPlaybackPreview = previewParams.get('preview') === 'background-playback';
const updatePreview = previewParams.get('preview') === 'update';
const offloadPreview = previewParams.get('preview') === 'audio-offload';
if (['settings','spring-settings'].includes(previewParams.get('preview')) || isBackgroundPlaybackPreview || updatePreview || offloadPreview) {
  state.firstLaunchVisible = false;
  state.showSettingsOverlay = true;
  document.getElementById('overlay-settings').style.transition = 'none';
}
renderAll();
if (offloadPreview) {
  document.getElementById('offload-label').scrollIntoView({ block: 'center' });
}
if (updatePreview) {
  document.getElementById('dialog-scrim').style.transition = 'none';
  document.getElementById('dialog-card').style.transition = 'none';
  document.querySelector('#overlay-settings .overlay-scroll').scrollTop = 100000;
  checkUpdate(previewParams.get('result') || 'available');
}
if (isBackgroundPlaybackPreview) {
  document.querySelector('#overlay-settings .overlay-scroll').scrollTop = 210;
  if (location.hash === '#widget') {
    const style = document.createElement('style');
    style.textContent = '#dialog-scrim, #dialog-scrim * {transition:none!important;animation:none!important}';
    document.head.appendChild(style);
    openWidgetDialog("4×2");
  }
}
applyLyricOffsetVariant();
startPlaybackTicker();
if (previewParams.get('preview') === 'review') reviewPage('mine');
if (previewParams.get('preview') === 'feedback') {
  state.firstLaunchVisible = false;
  switchTab('mine');
  openFeedbackDialog();
}
if (location.search === '?preview=favorites') {
  state.firstLaunchVisible = false;
  jumpTo('favorites');
}
if (previewParams.get('preview') === 'leaderboard') {
  state.firstLaunchVisible = false;
  switchTab('leaderboard');
}
if (previewParams.get('preview') === 'search') {
  state.firstLaunchVisible = false;
  state.searchKeyword = '周杰伦';
  state.submittedSearch = { keyword: '周杰伦', platform: state.platformSearch };
  state.showSearchHistory = false;
  state.searchCategory = previewParams.get('category') === 'playlist' ? 'playlist' : 'song';
  populateSearchPage(state.searchCategory, 1);
  renderSearch();
  openGlobalSearch(false);
}

// 独立预览演示三个页面之间的双向切换，用户主动操作即停止自动切换。
let demoTimers = [];
function stopPlayerDemo() {
  demoTimers.forEach(clearTimeout);
  demoTimers = [];
}
function replayPlayerDemo() {
  stopPlayerDemo();
  closeQueueSheet();
  closeLyricOffsetPopup();
  if (alignScrim.classList.contains('active')) closeLyricAlignment();
  closeDialog();
  showPlayer('mini', true);
  const steps = ['cover', 'lyrics', 'mini', 'lyrics', 'cover', 'mini'];
  demoTimers = steps.map((page, i) => setTimeout(() => showPlayer(page), 1100 + i * 1600));
}
if (location.search === '?preview=player-transition') {
  document.documentElement.classList.add('motion-preview');
  state.firstLaunchVisible = false;
  setSourceDemo('ok');
  state.isPlaying = true;
  renderAll();
  document.addEventListener('pointerdown', stopPlayerDemo, true);
  document.addEventListener('keydown', stopPlayerDemo, true);
  if (!reduceMotion.matches) replayPlayerDemo();
}

const PAGE_ROUTE_MAP = {
  discover: () => jumpTo('playlist'),
  playlist: () => jumpTo('playlist'),
  leaderboard: () => jumpTo('leaderboard'),
  search: () => jumpTo('search'),
  mine: () => jumpTo('mine'),
  favorites: () => jumpTo('favorites'),
  history: () => jumpTo('history'),
  'local-music': () => jumpTo('local-music'),
  'cached-audio': () => jumpTo('cached-audio'),
  cache: () => jumpTo('cached-audio'),
  detail: () => jumpTo('detail'),
  'songlist-detail': () => jumpTo('detail'),
  settings: () => jumpTo('settings'),
  skins: () => jumpTo('skins'),
  display: () => jumpTo('display'),
  source: () => jumpTo('source'),
  webdav: () => jumpTo('webdav'),
  backup: () => jumpTo('backup'),
  'local-backup': () => jumpTo('backup'),
  'bg-protection': () => jumpTo('bg-protection'),
  agreement: () => jumpTo('agreement'),
  player: () => jumpTo('player-cover'),
  lyrics: () => jumpTo('player-lyrics'),
  'audio-effects': () => jumpTo('audio-effects'),
  gallery: () => {
    closeDialog();
    state.firstLaunchVisible = false;
    state.agreementRejected = false;
    renderFirstLaunch();
    globalThis.openGalleryOverlay?.();
    syncChromeVisibility();
  },
  'agreement-doc': () => jumpTo('agreement-doc'),
  queue: () => jumpTo('queue'),
  comments: () => jumpTo('comments'),
  'player-cover': () => jumpTo('player-cover'),
  'player-lyrics': () => jumpTo('player-lyrics'),
};

function normalizePageRoute(raw) {
  if (typeof raw !== 'string') return '';
  return raw.trim().replace(/^#?\/+|\/+$/g, '').toLowerCase();
}

function applyPageRoute(pageName) {
  const key = normalizePageRoute(pageName);
  const handler = PAGE_ROUTE_MAP[key];
  if (!handler) return false;
  try {
    handler();
    return true;
  } catch (err) {
    console.error('[router] applyPageRoute failed:', key, err);
    return false;
  }
}

function resolveInitialPageRoute() {
  const paramPage = previewParams.get('page');
  if (paramPage) return paramPage;
  if (location.hash && location.hash.startsWith('#/')) {
    return location.hash.slice(2);
  }
  return '';
}

function prepareMotionPreview() {
  closeDialog();
  globalThis.closeGalleryOverlay?.();
  state.firstLaunchVisible = false;
  state.agreementRejected = false;
  if (!state.sourceImported) setSourceDemo('ok');
  state.isPlaying = true;
}

function previewCoverEffectsMotion() {
  prepareMotionPreview();
  state.coverEffects = { ring: true, ambient: true, colorful: true };
  state.coverEffectsPopoverOpen = false;
  renderAll();
  openFullPlayer(false, true);
  requestAnimationFrame(() => {
    syncCoverEffectsButton();
    toggleCoverEffectsPopover();
  });
}

function previewPlayerTransitionMotion() {
  prepareMotionPreview();
  renderAll();
  replayPlayerDemo();
}

function previewFavHeartMotion() {
  prepareMotionPreview();
  renderAll();
  openFullPlayer(false, true);
  requestAnimationFrame(() => {
    triggerFavHeartAnimation();
  });
}

registerGlobals({
  switchTab,
  setSourceDemo,
  setAppearanceMode,
  setTheme,
  setThemePreset,
  toggleDynamicColor,
  setPlaylistCols,
  syncChromeVisibility,
  toggleCompactNav,
  toggleOriginalPlatformName,
  setMiniBar,
  setViewState,
  reviewPage,
  jumpTo,
  applyPageRoute,
  renderAll,
  stopPlayerDemo,
  replayPlayerDemo,
  previewCoverEffectsMotion,
  previewPlayerTransitionMotion,
  previewFavHeartMotion,
});

// 独立演示入口使用已有的正常音源模拟，便于直接体验播放和唱针动画。
if (previewParams.get('demoArt') === '1') setSourceDemo('ok');
import { initMiniNotes } from '../pages/player/mini-notes.js';
const textureOptions = document.querySelectorAll('button[data-texture]');
const textureLayer = document.querySelector('.mini-texture');
function selectTexture(mode) {
  textureLayer.dataset.mode = mode;
  textureOptions.forEach(button => {
    const selected = button.dataset.texture === mode;
    button.classList.toggle('active', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
}
textureOptions.forEach(button => {
  button.addEventListener('click', () => selectTexture(button.dataset.texture));
});
const texturePreview = previewParams.get('preview') === 'mini-texture';
document.documentElement.classList.toggle('texture-preview', texturePreview);
selectTexture(texturePreview ? 'vinyl' : 'plain');
initMiniNotes(texturePreview);
function syncTextureVisibility() {
  textureLayer.hidden = document.hidden;
}
document.addEventListener('visibilitychange', syncTextureVisibility);
syncTextureVisibility();
if (texturePreview || previewParams.get('preview') === 'spring-motion') {
  prepareMotionPreview();
  renderAll();
}
const initialPageRoute = resolveInitialPageRoute();
if (initialPageRoute) {
  applyPageRoute(initialPageRoute);
}

window.addEventListener('hashchange', () => {
  if (location.hash && location.hash.startsWith('#/')) {
    applyPageRoute(location.hash.slice(2));
  }
});

export {
  switchTab,
  setSourceDemo,
  setAppearanceMode,
  setTheme,
  setThemePreset,
  toggleDynamicColor,
  setPlaylistCols,
  syncChromeVisibility,
  toggleCompactNav,
  toggleOriginalPlatformName,
  setMiniBar,
  setViewState,
  reviewPage,
  jumpTo,
  applyPageRoute,
  renderAll,
  stopPlayerDemo,
  replayPlayerDemo,
  previewCoverEffectsMotion,
  previewPlayerTransitionMotion,
  previewFavHeartMotion,
};
