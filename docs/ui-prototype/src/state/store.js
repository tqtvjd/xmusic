import { registerGlobals } from '../core/registry.js';
import { DYNAMIC_SIM, THEME_PRESETS, TRACKS } from './mock/tracks.js';

const state = {
  tab: 'playlist',
  autoUpdate: true,
  updateStatus: '当前版本 v1.1.4',
  appVersionName: '1.1.4', // 原型示例值，Android 端读取已安装 APK 的版本名。
  themeMode: 'light',
  appearanceMode: 'light', // system | light | dark | amoled
  themePreset: 'coral',
  dynamicColor: false,
  playlistCols: 2,
  compactNav: false,
  showOriginalPlatformName: false,
  showCommentEntry: true,
  lyricFontSize: 'normal', // small | normal | large
  showLyricTranslation: true,
  showLyricRomaji: false,
  bluetoothLyricEnabled: false,
  bgBatteryOptimizationIgnored: false,
  bgNotificationEnabled: true,
  desktopLyricEnabled: false,
  desktopLyricLocked: false,
  desktopLyricDoubleLine: true,
  desktopLyricShowTranslation: true,
  desktopLyricFontSize: 18,
  desktopLyricColor: '#F5B73B',
  desktopLyricFollowCover: false,
  desktopLyricSwitchAnimation: true,
  desktopLyricCoverAccent: null,
  desktopLyricPreviewIndex: 0,
  desktopLyricYFraction: 0.44,
  desktopLyricPanelOpen: false,
  desktopLyricStyleOpen: false,
  desktopLyricPlaying: true,
  playbackSpeed: 1.0,
  detailSearchOpen: false,
  detailSearchQuery: '',
  favoritesSearchOpen: false,
  favoritesSearchQuery: '',
  favSortBy: 'manual', // manual | title | artist | album
  favSortOrder: 'asc', // asc | desc
  queueSearchOpen: false,
  queueSearchQuery: '',
  showMiniBar: true,
  viewState: 'normal',
  sourceImported: false,
  sourceLoading: false,
  sourceInitFailed: false,
  playbackError: null,
  platformPlaylist: '酷狗音乐',
  sortPlaylist: 'recommend',
  playlistTag: '默认',
  platformBoard: '酷狗音乐',
  selectedBoard: 'kg_6666',
  platformSearch: '聚合搜索',
  searchCategory: 'song',
  platformPopupTarget: null,
  searchPlatformDropdownOpen: false,
  searchKeyword: '',
  submittedSearch: null,
  showSearchHistory: true,
  tabIndicatorPrev: {},
  tabLoadingGroup: null,
  currentTrackId: 't1',
  isPlaying: false,
  isFav: false,
  playbackMs: 108000, // 模拟播放进度（毫秒），用于演示歌词定位与点击跳转
  offsetPopupVariant: 'popover', // 歌词偏移浮层形态：popover 贴边卡片 / dialog 居中面板 / sheet 底部浮层
  quality: 'FLAC',
  mobileNetworkQuality: 'FOLLOW_PREFERRED', // 移动网络独立播放音质：FOLLOW_PREFERRED | 128k | 320k | FLAC
  networkMode: 'online', // Phase 3 演示态：online | offline | portal | weak-lossless
  weakHintDismissedTrackId: null,
  weakDowngradedTrackId: null,
  autoPlayOnLaunch: false,
  autoSwitchSource: true,
  autoSwitchSourceMode: 'PLAYABLE_FIRST',
  audioOffload: false,
  smartSkipDurationMismatch: false,
  switchedTrackPlatforms: {},
  lyricStatus: 'normal',
  cacheLimit: '512 MB',
  cacheAudioUsedMb: 116, // 用于演示清空缓存的音频缓存示例用量。
  cacheOtherUsedMb: 12, // 图片与歌词/元数据缓存示例用量。
  webDav: { serverUrl: '', username: '', password: '', remoteDir: '/XMusic', includeScripts: false },
  webDavBusy: false,
  webDavNotice: '',
  webDavError: false,
  webDavCredentialsUnavailable: false,
  webDavPasswordVisible: false,
  favoriteIds: ['t1', 't2', 't3', 't4', 't5', 't6', 'st7', 'st8', 'st9', 'st10', 'st11', 'st12', 'st13', 'st14', 'st15', 'st16', 'st17', 'st19', 'st20', 'st21', 'st23', 'st24'],
  favoriteCategories: [
    { id: 'default', name: '默认收藏', isDefault: true, trackIds: ['t1', 't2', 't3', 't4', 't5', 't6', 'st7', 'st9', 'st10', 'st12', 'st14', 'st15', 'st16', 'st21', 'st24'] },
    { id: 'cat_night', name: '深夜循环', isDefault: false, trackIds: ['t2', 't5', 't6', 'st8', 'st11', 'st13', 'st14', 'st23'] },
    { id: 'cat_work', name: '专注写码', isDefault: false, trackIds: ['t4', 't3', 'st9', 'st17', 'st19', 'st20'] }
  ],
  selectedFavCategoryId: '__all__',
  favTab: 'tracks', // tracks | songlists
  favoriteSongListIds: ['1', '2', '3'],
  historyIds: ['t1', 't4', 't5', 't2', 't3', 't6', 'st7', 'st8', 'st9', 'st10', 'st11', 'st12', 'st13', 'st14'],
  queue: [...TRACKS.slice(0, 5)],
  selectedDetailPlaylist: null,
  selectedArtistDetail: null,
  artistDetailTab: 'songs',
  artistDetailSearchOpen: false,
  artistDetailSearchQuery: '',
  selectedAlbumDetail: null,
  albumDetailSearchOpen: false,
  albumDetailSearchQuery: '',
  detailBackStack: [],
  playerOrigin: null,
  artistBioExpanded: false,
  albumBioExpanded: false,
  showFavoritesOverlay: false,
  showHistoryOverlay: false,
  showLocalMusicOverlay: false,
  showCachedAudioOverlay: false,
  cachedAudioOrigin: 'mine', // 'mine' | 'settings'
  cachedAudio: {
    entries: [
      { key: 'wy_t1_FLAC', trackId: 't1', quality: 'FLAC', sizeMb: 38.6, lastTouchLabel: '刚刚', lastTouchTs: 1735613800000 },
      { key: 'tx_t2_320k', trackId: 't2', quality: '320k', sizeMb: 9.4, lastTouchLabel: '18 分钟前', lastTouchTs: 1735612700000 },
      { key: 'wy_t3_FLAC24', trackId: 't3', quality: 'FLAC24', sizeMb: 52.8, lastTouchLabel: '1 小时前', lastTouchTs: 1735610000000 },
      { key: 'kg_t4_320k', trackId: 't4', quality: '320k', sizeMb: 8.9, lastTouchLabel: '3 小时前', lastTouchTs: 1735603000000 },
      { key: 'kw_t5_FLAC', trackId: 't5', quality: 'FLAC', sizeMb: 34.2, lastTouchLabel: '5 小时前', lastTouchTs: 1735595000000 },
      { key: 'wy_t6_128k', trackId: 't6', quality: '128k', sizeMb: 3.9, lastTouchLabel: '昨天', lastTouchTs: 1735540000000 },
      { key: 'tx_st7_FLAC', trackId: 'st7', quality: 'FLAC', sizeMb: 31.5, lastTouchLabel: '昨天', lastTouchTs: 1735520000000 },
      { key: 'kg_st8_128k', trackId: 'st8', quality: '128k', sizeMb: 3.6, lastTouchLabel: '2 天前', lastTouchTs: 1735450000000 },
    ],
    unidentifiedMb: 8.2, // 旧版缺少标签且无法匹配曲目的完整音频
    fragments: [
      { key: 'kw_st9_FLAC', trackId: 'st9', quality: 'FLAC', cachedMb: 12.6, totalMb: 30.0, lastTouchLabel: '10 分钟前', lastTouchTs: 1735613200000 },
      { key: 'wy_st10_320k', trackId: 'st10', quality: '320k', cachedMb: 3.8, totalMb: 8.6, lastTouchLabel: '2 小时前', lastTouchTs: 1735606000000 },
      { key: 'kg_st11_128k', trackId: 'st11', quality: '128k', cachedMb: 1.4, totalMb: null, lastTouchLabel: '昨天', lastTouchTs: 1735542000000 },
    ],
    unidentifiedFragmentMb: 0.6, // 极少数无标签临时片段
    searchOpen: false,
    searchQuery: '',
    sortBy: 'recent', // 'recent' | 'size' | 'quality' | 'title'
    qualityFilter: 'all', // 'all' | 'lossless' | 'hq' | 'standard'
    manageMode: false,
    selectedKeys: [],
  },
  localMusic: {
    authMode: 'both', // 'none' | 'denied' | 'saf' | 'mediastore' | 'both'
    activeTab: 'tracks', // 'tracks' | 'folders' | 'artists' | 'albums'
    selectedGroupKey: null,
    searchOpen: false,
    searchQuery: '',
    sortBy: 'added', // 'added' | 'title' | 'artist' | 'size'
    minDurationSec: 30, // 0 | 30 | 60
    hideSystemDirs: true,
    excludedFolders: [],
    safFolders: [
      { id: 'saf_1', name: 'CloudMusic', path: '/Download/CloudMusic', count: 3 },
    ],
    scanning: false,
    lastScanLabel: '刚刚扫描',
    removedTrackIds: [],
    includeMissingDemo: false,
  },
  widgetAdded: false,
  showSettingsOverlay: false,
  showDisplayOverlay: false,
  showSkinOverlay: false,
  skinId: 'default',
  skinName: '默认主题',
  skinCoverRatio: 1,
  showBgProtectionOverlay: false,
  showAudioEffectsOverlay: false,
  audioEffectsFromPlayer: false,
  audioEffects: {
    equalizerEnabled: false,
    presetId: 'pop',
    bandLevelsDb: [2.0, 1.0, 0.0, 1.5, 2.5],
    loudnessEnabled: false,
    loudnessLevel: 'standard',
    crossfadeSeconds: 0
  },
  coverEffects: {
    ambient: true,
    ring: false,
    colorful: true
  },
  coverEffectsPopoverOpen: false,
  showSourceOverlay: false,
  showWebDavOverlay: false,
  showLocalBackupOverlay: false,
  localBackup: { exportFormat: 'xmusic', includeScripts: false, lxIncludeHistory: false, notice: '', error: false },
  showAgreementOverlay: false,
  firstLaunchVisible: false,
  agreementRejected: false,
  agreementAccepted: true,
  isFullPlayerOpen: false
};

/* ============================================================
   主题色与动态取色应用
   ============================================================ */
function resolvedThemeMode() {
  if (state.appearanceMode === 'system') {
    return window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches ? 'dark' : 'light';
  }
  return state.appearanceMode || state.themeMode || 'light';
}

function applyThemeTokens() {
  const effectiveMode = resolvedThemeMode();
  state.themeMode = effectiveMode;
  document.documentElement.setAttribute('data-theme', effectiveMode);
  const source = state.dynamicColor ? DYNAMIC_SIM : THEME_PRESETS[state.themePreset];
  const palKey = effectiveMode === 'light' ? 'light' : 'dark';
  const pal = source[palKey];
  const root = document.documentElement.style;
  root.setProperty('--color-primary', pal.p);
  root.setProperty('--color-on-primary', pal.onP);
  root.setProperty('--color-primary-container', pal.pc);
  root.setProperty('--color-on-primary-container', pal.onPc);
  root.setProperty('--color-primary-glow', pal.glow);

  document.querySelectorAll('[data-ctrl="theme"]').forEach(b => b.classList.toggle('active', b.dataset.val === effectiveMode));
  const dynBtn = document.getElementById('ctrl-dynamic-btn');
  if (dynBtn) {
    dynBtn.classList.toggle('active', state.dynamicColor);
    dynBtn.textContent = state.dynamicColor ? '动态取色：开' : '动态取色：关';
  }
  renderConsoleThemePills();
  document.dispatchEvent(new Event('appearancechange'));
}

function renderConsoleThemePills() {
  const box = document.getElementById('console-theme-pills');
  if (!box) return;
  box.innerHTML = Object.entries(THEME_PRESETS).map(([k, v]) => `
    <button class="ctrl-btn ${!state.dynamicColor && state.themePreset === k ? 'active' : ''}" onclick="setThemePreset('${k}')">
      <span class="swatch-dot" style="background:${v.swatch};"></span>${v.name}
    </button>
  `).join('');
}

registerGlobals({
  state,
  resolvedThemeMode,
  applyThemeTokens,
  renderConsoleThemePills,
});

export {
  state,
  resolvedThemeMode,
  applyThemeTokens,
  renderConsoleThemePills,
};
