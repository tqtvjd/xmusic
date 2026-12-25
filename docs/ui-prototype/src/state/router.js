import { registerGlobals } from '../core/registry.js';
import { SOURCES } from './mock/tracks.js';
import { state } from './store.js';

function switchTab(tab) {
  if (tab === 'search') {
    renderSearch();
    openGlobalSearch(state.showSearchHistory);
    return;
  }
  globalThis.closeGalleryOverlay?.();
  if (getSearchOrigin()) closeGlobalSearch();
  closeBoardSheet();
  state.tab = tab;
  state.selectedDetailPlaylist = null;
  state.showFavoritesOverlay = false;
  state.showHistoryOverlay = false;
  state.showSettingsOverlay = false;
  state.showDisplayOverlay = false;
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
  document.querySelectorAll('.screen').forEach(s => s.classList.remove('active', 'search-origin'));
  document.getElementById('screen-' + tab).classList.add('active');
  document.querySelectorAll('.nav-tab').forEach(n => n.classList.toggle('active', n.dataset.tab === tab));
  renderAll();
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
function setThemePreset(preset) { state.dynamicColor = false; state.themePreset = preset; applyThemeTokens(); renderAll(); }
function toggleDynamicColor() { state.dynamicColor = !state.dynamicColor; applyThemeTokens(); renderAll(); }
function setPlaylistCols(cols) {
  state.playlistCols = cols;
  document.querySelectorAll('[data-ctrl="cols"]').forEach(b => b.classList.toggle('active', Number(b.dataset.val) === cols));
  renderAll();
}
function syncChromeVisibility() {
  const phone = document.getElementById('phone');
  const galleryActive = Boolean(document.getElementById('overlay-gallery')?.classList.contains('active'));
  const hasOverlay = Boolean(
    state.selectedDetailPlaylist ||
    state.showFavoritesOverlay ||
    state.showHistoryOverlay ||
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
  const miniVisible = state.showMiniBar &&
    !document.activeElement?.matches('#screen-search input') &&
    !state.showSettingsOverlay &&
    !state.showDisplayOverlay &&
    !state.showBgProtectionOverlay &&
    !state.showAudioEffectsOverlay &&
    !state.showSourceOverlay &&
    !state.showWebDavOverlay &&
    !state.showLocalBackupOverlay &&
    !state.showAgreementOverlay &&
    !state.firstLaunchVisible &&
    !galleryActive;
  phone.classList.toggle('nav-hidden', hasOverlay || !!getSearchOrigin());
  phone.querySelector('.bottom-nav').inert = hasOverlay || !!getSearchOrigin();
  phone.classList.toggle('mini-visible', miniVisible);
  phone.classList.toggle('has-mini', miniVisible);
  phone.classList.toggle('compact-nav', state.compactNav);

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
  } else if (target === 'settings') {
    switchTab('mine');
    openSettingsOverlay();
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
  renderSettings();
  renderDetail();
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
if (isBackgroundPlaybackPreview || updatePreview || offloadPreview) {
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
  detail: () => jumpTo('detail'),
  'songlist-detail': () => jumpTo('detail'),
  settings: () => jumpTo('settings'),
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
