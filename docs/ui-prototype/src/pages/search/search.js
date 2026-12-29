import './search.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLAYLISTS, SEARCH_DEMO_TRACKS, TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

const SEARCH_PLATFORMS = [
  { id: '聚合搜索', short: '聚合', aliasShort: '聚合' },
  { id: '酷我音乐', short: '酷我', aliasShort: '小蜗' },
  { id: '网易云音乐', short: '网易', aliasShort: '小云' },
  { id: 'QQ音乐', short: 'QQ', aliasShort: '小企' },
  { id: '酷狗音乐', short: '酷狗', aliasShort: '小枸' },
  { id: '咪咕音乐', short: '咪咕', aliasShort: '小咪' }
];

const searchHistoryKey = 'xmusic-prototype-search-history';
let searchHistory = readSearchHistory();
const historyPreviewSize = 4;
let historyExpanded = false;

const SEARCH_HOT_BY_PLATFORM = {
  '聚合搜索': [
    { keyword: '周杰伦', badge: '热' },
    { keyword: '晴天', badge: '热' },
    { keyword: '陈奕迅', badge: '热' },
    { keyword: '稻香' },
    { keyword: '起风了' },
    { keyword: '林俊杰' },
    { keyword: '夜曲' },
    { keyword: '邓紫棋' },
    { keyword: '孤勇者' },
    { keyword: '兰亭序' },
    { keyword: '反方向的钟' },
    { keyword: '毛不易' }
  ],
  '酷我音乐': [
    { keyword: '周杰伦', badge: '热' },
    { keyword: '青花瓷', badge: '热' },
    { keyword: '稻香' },
    { keyword: '刀郎' },
    { keyword: '凤凰传奇' },
    { keyword: '海阔天空' },
    { keyword: '光辉岁月' },
    { keyword: '许嵩' },
    { keyword: '大鱼' },
    { keyword: '一路生花' }
  ],
  '网易云音乐': [
    { keyword: '陈奕迅', badge: '热' },
    { keyword: '告五人', badge: '新' },
    { keyword: '林俊杰' },
    { keyword: '方大同' },
    { keyword: '落日飞车' },
    { keyword: '陶喆' },
    { keyword: '万能青年旅店' },
    { keyword: '夜空中最亮的星' },
    { keyword: '晴天' },
    { keyword: '唯一' }
  ],
  'QQ 音乐': [
    { keyword: '周杰伦', badge: '热' },
    { keyword: '邓紫棋', badge: '热' },
    { keyword: '林俊杰' },
    { keyword: '汪苏泷' },
    { keyword: '张杰' },
    { keyword: '薛之谦' },
    { keyword: '单依纯' },
    { keyword: '七里香' },
    { keyword: '江南' },
    { keyword: '富士山下' }
  ],
  '酷狗音乐': [
    { keyword: 'DJ 车载串烧', badge: '热' },
    { keyword: '周杰伦', badge: '热' },
    { keyword: '海来阿木' },
    { keyword: '王菲' },
    { keyword: '起风了' },
    { keyword: '十年' },
    { keyword: '蓝莲花' },
    { keyword: '后来' },
    { keyword: '平凡之路' },
    { keyword: '光年之外' }
  ],
  '咪咕音乐': [
    { keyword: '周杰伦', badge: '热' },
    { keyword: '林俊杰', badge: '热' },
    { keyword: '五月天' },
    { keyword: '晴天' },
    { keyword: '倔强' },
    { keyword: '知足' },
    { keyword: '稻香' },
    { keyword: '突然好想你' },
    { keyword: '江南' },
    { keyword: '夜曲' }
  ]
};

const SEARCH_SUGGEST_POOL = [
  '周杰伦 晴天', '周杰伦 稻香', '周杰伦 夜曲', '周杰伦 七里香', '周杰伦 兰亭序', '周杰伦 反方向的钟', '周杰伦 青花瓷',
  '晴天 吉他弹唱', '晴天 现场版', '稻香 Live',
  '陈奕迅 十年', '陈奕迅 富士山下', '陈奕迅 孤勇者', '陈奕迅 浮夸', '陈奕迅 淘汰',
  '林俊杰 江南', '林俊杰 修炼爱情', '林俊杰 曹操', '林俊杰 可惜没如果',
  '邓紫棋 泡沫', '邓紫棋 光年之外', '邓紫棋 句号', '邓紫棋 喜欢你',
  '起风了 买辣椒也用券', '大鱼 周深', '夜空中最亮的星 逃跑计划', '海阔天空 Beyond',
  '毛不易 消愁', '毛不易 像我这样的人', '五月天 倔强', '五月天 突然好想你',
  '方大同 爱爱爱', '陶喆 爱很简单', '薛之谦 演员', '许嵩 素颜', '单依纯 永不失联的爱'
];

const searchSuggestState = {
  keyword: '',
  items: [],
  isLoading: false,
  timer: null,
  hotLoading: false,
  hotPageOffset: 0
};

const ICON_ARROW_UP_LEFT = `<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M17 17L7 7"/><path d="M7 16V7h9"/></svg>`;
const ICON_REFRESH_SM = `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12a9 9 0 1 1-2.64-6.36"/><path d="M21 3v6h-6"/></svg>`;

function readSearchHistory() {
  try {
    const entries = JSON.parse(localStorage.getItem(searchHistoryKey) || '[]');
    return entries.filter(entry => typeof entry?.keyword === 'string' && entry.keyword.trim()
      && SEARCH_PLATFORMS.some(platform => platform.id === entry.platform)).slice(0, 20);
  } catch {
    return [];
  }
}

function saveSearchHistory(entries) {
  searchHistory = entries;
  if (entries.length <= historyPreviewSize) historyExpanded = false;
  try { localStorage.setItem(searchHistoryKey, JSON.stringify(entries)); } catch {}
}

function getHotKeywordsForPlatform(platformId) {
  const list = SEARCH_HOT_BY_PLATFORM[platformId] || SEARCH_HOT_BY_PLATFORM['聚合搜索'];
  if (!searchSuggestState.hotPageOffset) return list;
  const offset = searchSuggestState.hotPageOffset % list.length;
  return [...list.slice(offset), ...list.slice(0, offset)];
}

function refreshSearchHotKeywords() {
  searchSuggestState.hotLoading = true;
  const content = document.getElementById('search-content');
  if (content && state.showSearchHistory && !state.searchKeyword.trim()) {
    renderSearchDiscovery(content);
  }
  setTimeout(() => {
    searchSuggestState.hotLoading = false;
    searchSuggestState.hotPageOffset = (searchSuggestState.hotPageOffset + 2) % 10;
    const cur = document.getElementById('search-content');
    if (cur && state.showSearchHistory && !state.searchKeyword.trim()) {
      renderSearchDiscovery(cur);
    }
  }, 280);
}

function computeLocalSuggestions(query) {
  const q = query.trim().toLowerCase();
  if (!q) return [];
  const hotPool = (SEARCH_HOT_BY_PLATFORM[state.platformSearch] || SEARCH_HOT_BY_PLATFORM['聚合搜索']).map(h => h.keyword);
  const all = Array.from(new Set([...SEARCH_SUGGEST_POOL, ...hotPool]));
  const starts = all.filter(item => item.toLowerCase().startsWith(q) && item.toLowerCase() !== q);
  const contains = all.filter(item => !item.toLowerCase().startsWith(q) && item.toLowerCase().includes(q));
  const merged = [...starts, ...contains].slice(0, 8);
  if (merged.length) return merged;
  return [`${query.trim()} Live`, `${query.trim()} 伴奏`, `${query.trim()} 吉他版`, `${query.trim()} 精选歌单`];
}

function scheduleSearchSuggest(rawValue) {
  const trimmed = rawValue.trim();
  clearTimeout(searchSuggestState.timer);
  if (!trimmed) {
    searchSuggestState.keyword = '';
    searchSuggestState.items = [];
    searchSuggestState.isLoading = false;
    const content = document.getElementById('search-content');
    if (content && state.showSearchHistory) renderSearchDiscovery(content);
    return;
  }
  searchSuggestState.keyword = trimmed;
  searchSuggestState.isLoading = true;
  const content = document.getElementById('search-content');
  if (content && state.showSearchHistory) renderSearchSuggestions(content);
  searchSuggestState.timer = setTimeout(() => {
    if (state.searchKeyword.trim() !== trimmed || !state.showSearchHistory) return;
    searchSuggestState.items = computeLocalSuggestions(trimmed);
    searchSuggestState.isLoading = false;
    const cur = document.getElementById('search-content');
    if (cur && state.showSearchHistory) renderSearchSuggestions(cur);
  }, 220);
}

function highlightSuggestMatch(text, query) {
  const safeText = escapeHtml(text);
  const q = query.trim();
  if (!q) return safeText;
  const idx = text.toLowerCase().indexOf(q.toLowerCase());
  if (idx < 0) return safeText;
  const before = escapeHtml(text.slice(0, idx));
  const match = escapeHtml(text.slice(idx, idx + q.length));
  const after = escapeHtml(text.slice(idx + q.length));
  return `${before}<span class="search-suggest-match">${match}</span>${after}`;
}

function fillSearchKeywordFromSuggest(keyword) {
  state.searchKeyword = keyword;
  state.showSearchHistory = true;
  const input = document.querySelector('#screen-search .search-input');
  if (input) {
    input.value = keyword;
    if (input.nextElementSibling) input.nextElementSibling.hidden = !keyword;
    input.focus();
  }
  scheduleSearchSuggest(keyword);
}

function renderSearchSuggestions(container) {
  const query = state.searchKeyword.trim();
  container.replaceChildren();
  const wrap = document.createElement('section');
  wrap.className = 'search-suggest-list';
  wrap.setAttribute('aria-label', '搜索联想建议');

  // 首行直搜项，确保输入随时可一键直搜
  const directItem = document.createElement('div');
  directItem.className = 'search-suggest-item';
  const directBtn = document.createElement('button');
  directBtn.type = 'button';
  directBtn.className = 'search-suggest-main direct';
  directBtn.innerHTML = `<span class="search-suggest-icon">${ICONS.searchRounded(16, 'currentColor')}</span><span class="search-suggest-text">搜索 “${escapeHtml(query)}”</span>`;
  directBtn.onclick = () => triggerHtmlSearch();
  directItem.append(directBtn);
  wrap.append(directItem);

  for (const suggestion of searchSuggestState.items) {
    const item = document.createElement('div');
    item.className = 'search-suggest-item';
    const mainBtn = document.createElement('button');
    mainBtn.type = 'button';
    mainBtn.className = 'search-suggest-main';
    mainBtn.innerHTML = `<span class="search-suggest-icon">${ICONS.searchRounded(16, 'currentColor')}</span><span class="search-suggest-text">${highlightSuggestMatch(suggestion, query)}</span>`;
    mainBtn.onclick = () => {
      state.searchKeyword = suggestion;
      triggerHtmlSearch();
    };
    const fillBtn = document.createElement('button');
    fillBtn.type = 'button';
    fillBtn.className = 'search-suggest-fill';
    fillBtn.setAttribute('aria-label', `将「${suggestion}」填入搜索框`);
    fillBtn.innerHTML = ICON_ARROW_UP_LEFT;
    fillBtn.onclick = () => fillSearchKeywordFromSuggest(suggestion);
    item.append(mainBtn, fillBtn);
    wrap.append(item);
  }

  if (searchSuggestState.isLoading && !searchSuggestState.items.length) {
    const status = document.createElement('div');
    status.className = 'search-suggest-status';
    status.innerHTML = `<span class="search-loading-spinner" aria-hidden="true"></span><span>正在联想相关搜索词...</span>`;
    wrap.append(status);
  }

  container.append(wrap);
}

function requestSearchHistoryClear() {
  showActionDialog('清空搜索历史？', '将删除所有平台的搜索记录，无法撤销。',
    '<button class="btn-primary-pill fav-danger" onclick="saveSearchHistory([]);renderSearch();closeDialog()">确认清空</button>');
}

function renderSearchDiscovery(container) {
  if (state.searchKeyword.trim()) {
    renderSearchSuggestions(container);
    return;
  }
  container.replaceChildren();
  const hotList = getHotKeywordsForPlatform(state.platformSearch);
  if (!searchHistory.length && !hotList.length) {
    container.innerHTML = `
      <div class="state-box">
        <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24)}</div>
        <p class="state-title">探索想听的音乐</p>
        <p class="state-desc">输入歌名、歌手、专辑或歌单名，选择平台后点击搜索</p>
      </div>`;
    return;
  }

  const wrap = document.createElement('div');
  wrap.className = 'search-discovery';

  // 1. 搜索历史（紧凑胶囊流，不挤占首屏热搜）
  if (searchHistory.length) {
    const historySection = document.createElement('section');
    historySection.setAttribute('aria-labelledby', 'search-history-title');
    historySection.innerHTML = `
      <div class="search-section-header">
        <h3 id="search-history-title">搜索历史</h3>
        <div class="history-actions">
          ${searchHistory.length > historyPreviewSize ? '<button type="button" class="search-section-action history-toggle" aria-controls="history-keywords"></button>' : ''}
          <button type="button" class="search-section-action" onclick="requestSearchHistoryClear()">清空</button>
        </div>
      </div>
      <div class="search-history-chips" id="history-keywords"></div>`;
    const chipsWrap = historySection.querySelector('.search-history-chips');
    for (const entry of searchHistory) {
      const chip = document.createElement('div');
      chip.className = 'search-history-chip';

      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'search-history-chip-btn';
      const platObj = SEARCH_PLATFORMS.find(p => p.id === entry.platform);
      const platShort = entry.platform === '聚合搜索'
        ? ''
        : (state.showOriginalPlatformName ? platObj?.short : (platObj?.aliasShort || platObj?.short)) || '';
      btn.innerHTML = `<span class="search-history-chip-kw"></span>${platShort ? `<span class="search-history-chip-plat">· ${escapeHtml(platShort)}</span>` : ''}`;
      btn.querySelector('.search-history-chip-kw').textContent = entry.keyword;
      btn.onclick = () => {
        state.searchKeyword = entry.keyword;
        state.platformSearch = entry.platform;
        triggerHtmlSearch();
      };

      const remove = document.createElement('button');
      remove.type = 'button';
      remove.className = 'search-history-chip-del';
      remove.setAttribute('aria-label', `删除搜索记录 ${entry.keyword}（${getPlatformDisplayName(entry.platform)}）`);
      remove.innerHTML = ICONS.closeRounded;
      remove.onclick = event => {
        const index = searchHistory.indexOf(entry);
        saveSearchHistory(searchHistory.filter(record => record !== entry));
        renderSearch();
        if (event.detail !== 0) return;
        const remaining = document.querySelectorAll('.search-history-chip-del');
        (remaining[index] || remaining[index - 1] || document.querySelector('#screen-search input'))?.focus({ preventScroll: true });
      };

      chip.append(btn, remove);
      chipsWrap.append(chip);
    }
    const toggle = historySection.querySelector('.history-toggle');
    if (toggle) {
      const refresh = () => {
        toggle.textContent = historyExpanded ? '收起' : `展开 (${searchHistory.length})`;
        toggle.setAttribute('aria-expanded', String(historyExpanded));
        chipsWrap.classList.toggle('collapsed', !historyExpanded);
        Array.from(chipsWrap.children).forEach((chip, index) => {
          chip.hidden = !historyExpanded && index >= historyPreviewSize;
        });
      };
      toggle.onclick = () => { historyExpanded = !historyExpanded; refresh(); };
      refresh();
    }
    wrap.append(historySection);
  }

  // 2. 热门搜索（双列紧凑序号榜）
  const hotSection = document.createElement('section');
  hotSection.setAttribute('aria-labelledby', 'search-hot-title');
  const platformBadgeText = state.platformSearch === '聚合搜索'
    ? '综合热榜'
    : getPlatformDisplayName(state.platformSearch);
  hotSection.innerHTML = `
    <div class="search-section-header">
      <h3 id="search-hot-title">热门搜索 <span class="search-hot-source-tag">${escapeHtml(platformBadgeText)}</span></h3>
      <button type="button" class="search-section-action" onclick="refreshSearchHotKeywords()" aria-label="刷新热门搜索">${ICON_REFRESH_SM}<span>换一批</span></button>
    </div>`;

  if (searchSuggestState.hotLoading) {
    const skel = document.createElement('div');
    skel.className = 'search-hot-skeleton';
    skel.innerHTML = Array.from({ length: 10 }).map(() => `<div class="skeleton" style="height:24px;border-radius:8px;"></div>`).join('');
    hotSection.append(skel);
  } else {
    const grid = document.createElement('div');
    grid.className = 'search-hot-grid';
    hotList.slice(0, 10).forEach((item, idx) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'search-hot-item';
      btn.innerHTML = `
        <span class="search-hot-rank ${idx < 3 ? 'top' : ''}">${idx + 1}</span>
        <span class="search-hot-text"></span>
        ${item.badge ? `<span class="search-hot-badge">${lineIcon('M4 17l6-6 4 4 6-9m-6 0h6v6', 13)}${escapeHtml(item.badge)}</span>` : ''}`;
      btn.querySelector('.search-hot-text').textContent = item.keyword;
      btn.onclick = () => {
        state.searchKeyword = item.keyword;
        triggerHtmlSearch();
      };
      grid.append(btn);
    });
    hotSection.append(grid);
  }
  wrap.append(hotSection);

  container.append(wrap);
}

function renderSearchHistory(container) {
  renderSearchDiscovery(container);
}

const SEARCH_PAGE_SIZE = 8;
const SEARCH_CATEGORIES = [
  { id: 'song', name: '歌曲' },
  { id: 'playlist', name: '歌单' }
];
const searchPagination = {
  song: { items: [], page: 0, hasMore: false, isLoadingMore: false, loadMoreError: false, loadedKey: null, timer: null, requestToken: 0 },
  playlist: { items: [], page: 0, hasMore: false, isLoadingMore: false, loadMoreError: false, loadedKey: null, timer: null, requestToken: 0 }
};
let searchLoadMoreObserver = null;

function getSearchQueryKey() {
  const submitted = state.submittedSearch;
  if (!submitted) return null;
  return `${submitted.platform}::${submitted.keyword}`;
}

function getSearchPool(category) {
  const word = state.submittedSearch?.keyword.trim().toLowerCase() || '';
  const matches = (...fields) => fields.join(' ').toLowerCase().includes(word);
  const songs = SEARCH_DEMO_TRACKS.filter(t => matches(t.name, t.artist, t.album));
  const base = category === 'playlist'
    ? PLAYLISTS.filter(p => matches(p.name, p.author, p.desc) ||
        songs.some(t => p.desc.includes(t.name))).map(p => ({
          trackCount: TRACKS.length, platform:state.platformPlaylist, ...p
        }))
    : songs;
  const platform = state.submittedSearch?.platform || state.platformSearch;
  if (platform === '聚合搜索') return base;
  return base.map(item => ({ ...item, platform }));
}

function resetSearchPagination() {
  disconnectSearchLoadMoreObserver();
  for (const key of ['song', 'playlist']) {
    const pager = searchPagination[key];
    clearTimeout(pager.timer);
    pager.timer = null;
    pager.requestToken += 1;
    pager.items = [];
    pager.page = 0;
    pager.hasMore = false;
    pager.isLoadingMore = false;
    pager.loadMoreError = false;
    pager.loadedKey = null;
  }
}

function populateSearchPage(category, page) {
  const pool = getSearchPool(category);
  const start = (page - 1) * SEARCH_PAGE_SIZE;
  const slice = pool.slice(start, start + SEARCH_PAGE_SIZE);
  const pager = searchPagination[category];
  if (page === 1) pager.items = slice;
  else pager.items = [...pager.items, ...slice];
  pager.page = page;
  pager.hasMore = start + slice.length < pool.length;
  pager.loadedKey = getSearchQueryKey();
  return slice;
}

function renderSearchSkeleton() {
  if (state.searchCategory !== 'playlist') return renderSkeletonRows(6);
  return Array.from({ length: 6 }).map(() => `
    <div style="display:flex;align-items:center;gap:12px;padding:8px 0;">
      <div class="skeleton" style="width:56px;height:56px;border-radius:12px;flex-shrink:0;"></div>
      <div style="flex:1;">
        <div class="skeleton" style="height:15px;width:68%;margin-bottom:8px;"></div>
        <div class="skeleton" style="height:12px;width:46%;"></div>
      </div>
    </div>
  `).join('');
}

function searchTrackRowHtml(track, index) {
  return trackRowHtml(track, index, true, false)
    .replace('<div class="track-row ', '<div class="track-row search-result-item ');
}

function searchPlaylistRowHtml(playlist) {
  const isAggregate = (state.submittedSearch?.platform || state.platformSearch) === '聚合搜索';
  const platformBadge = isAggregate
    ? `<span class="search-platform-tag">${getPlatformDisplayName(playlist.platform)}</span>`
    : '';
  return `
    <div class="search-playlist-row search-result-item" onclick="openSearchPlaylistDetail('${playlist.id}')">
      ${coverHtml(playlist.grad, 'search-playlist-cover', '').replace('class="cover ', `data-search-playlist-cover="${playlist.id}" class="cover `)}
      <div class="search-playlist-meta">
        <div class="search-playlist-name" data-search-playlist-title="${playlist.id}">${maybeLong(playlist.name)}</div>
        <div class="search-playlist-sub">
          ${platformBadge}
          <span class="search-playlist-sub-text">${playlist.author} · ${playlist.trackCount}首 · ${playlist.playCount}播放</span>
        </div>
      </div>
      ${ICONS.chevronRight}
    </div>
  `;
}

function renderSearchFooterHtml(pager) {
  if (!pager.items.length) return '';
  if (pager.isLoadingMore) {
    return `<div id="search-list-footer" class="search-list-footer" role="status" aria-live="polite">
      <span class="search-loading-spinner" aria-hidden="true"></span>
      <span>正在加载更多...</span>
    </div>`;
  }
  if (pager.loadMoreError) {
    return `<div id="search-list-footer" class="search-list-footer" role="status">
      <span>加载失败，</span>
      <button type="button" class="text-action-btn" style="height:28px;padding:0 6px;color:var(--color-primary);" onclick="loadMoreSearchResults('${state.searchCategory}', true)">点击重试</button>
    </div>`;
  }
  if (!pager.hasMore) {
    return `<div id="search-list-footer" class="search-list-footer" role="status">
      <span class="search-end-hint">没有更多了~</span>
    </div>`;
  }
  return `<div id="search-list-footer" class="search-list-footer" aria-hidden="true"></div>`;
}

function renderSearchResultsBody() {
  if (resultFeedback.search.status !== 'normal') {
    return renderResultFeedback('search');
  }
  const category = state.searchCategory;
  const pager = searchPagination[category];
  const currentKey = getSearchQueryKey();
  if (currentKey && pager.loadedKey !== currentKey) {
    populateSearchPage(category, 1);
  }
  if (!pager.items.length) {
    return `<div class="state-box" role="status">
      <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24, 'currentColor')}</div>
      <p class="state-title">未找到相关${category === 'playlist' ? '歌单' : '歌曲'}</p>
      <p class="state-desc">试试其他关键词或切换搜索平台。</p>
    </div>`;
  }
  const rowsHtml = category === 'playlist'
    ? pager.items.map(p => searchPlaylistRowHtml(p)).join('')
    : pager.items.map((t, i) => searchTrackRowHtml(t, i)).join('');
  return `
    <div id="search-result-list" class="search-result-list">${rowsHtml}</div>
    ${renderSearchFooterHtml(pager)}
  `;
}

function disconnectSearchLoadMoreObserver() {
  if (searchLoadMoreObserver) {
    searchLoadMoreObserver.disconnect();
    searchLoadMoreObserver = null;
  }
}

function observeSearchLoadMoreTrigger() {
  disconnectSearchLoadMoreObserver();
  if (state.showSearchHistory || resultFeedback.search.status !== 'normal') return;
  const category = state.searchCategory;
  const pager = searchPagination[category];
  if (!pager.hasMore || pager.isLoadingMore || pager.loadMoreError) return;
  const root = document.getElementById('screen-search');
  const items = root?.querySelectorAll('#search-result-list .search-result-item');
  if (!root || !items || !items.length) return;
  // 滑动到倒数第 2 项可见时自动触发下一页加载（若当前仅 1 项则监听末项）。
  const triggerEl = items.length >= 2 ? items[items.length - 2] : items[items.length - 1];
  searchLoadMoreObserver = new IntersectionObserver(entries => {
    if (entries.some(entry => entry.isIntersecting)) {
      disconnectSearchLoadMoreObserver();
      loadMoreSearchResults(category);
    }
  }, { root, threshold: 0.1 });
  searchLoadMoreObserver.observe(triggerEl);
}

function loadMoreSearchResults(category, isRetry = false) {
  const pager = searchPagination[category];
  if (!pager || !pager.hasMore || pager.isLoadingMore) return;
  if (pager.loadMoreError && !isRetry) return;
  const queryKey = getSearchQueryKey();
  const token = ++pager.requestToken;
  pager.isLoadingMore = true;
  pager.loadMoreError = false;
  const footerEl = document.getElementById('search-list-footer');
  if (footerEl) footerEl.outerHTML = renderSearchFooterHtml(pager);

  clearTimeout(pager.timer);
  pager.timer = setTimeout(() => {
    if (pager.requestToken !== token || getSearchQueryKey() !== queryKey) return;
    const startIndex = pager.items.length;
    const appended = populateSearchPage(category, pager.page + 1);
    pager.isLoadingMore = false;
    if (state.showSearchHistory || state.searchCategory !== category) return;
    const listEl = document.getElementById('search-result-list');
    if (listEl && appended.length) {
      const appendedHtml = category === 'playlist'
        ? appended.map(p => searchPlaylistRowHtml(p)).join('')
        : appended.map((t, idx) => searchTrackRowHtml(t, startIndex + idx)).join('');
      listEl.insertAdjacentHTML('beforeend', appendedHtml);
    }
    const curFooter = document.getElementById('search-list-footer');
    if (curFooter) curFooter.outerHTML = renderSearchFooterHtml(pager);
    observeSearchLoadMoreTrigger();
  }, 550);
}

function switchSearchCategory(nextCategory) {
  if (state.searchCategory === nextCategory) return;
  const track = document.querySelector('.unified-tab-track[data-tab-group="searchCategory"]');
  if (track) {
    const activeBtn = track.querySelector('.unified-tab-item.active');
    if (activeBtn) {
      state.tabIndicatorPrev.searchCategory = {
        left: activeBtn.offsetLeft,
        width: activeBtn.offsetWidth,
        scrollLeft: track.parentElement ? track.parentElement.scrollLeft : 0
      };
    }
  }
  state.searchCategory = nextCategory;
  if (state.showSearchHistory) {
    renderSearch();
    return;
  }
  const currentKey = getSearchQueryKey();
  const pager = searchPagination[nextCategory];
  const needsFetch = Boolean(currentKey) && pager.loadedKey !== currentKey;
  if (needsFetch) {
    state.tabLoadingGroup = 'searchCategory';
    clearTimeout(tabLoadingTimer);
    requestResult('search', renderSearch, false, () => {
      if (resultFeedback.search.status === 'normal') {
        populateSearchPage(state.searchCategory, 1);
      }
      if (state.tabLoadingGroup === 'searchCategory') state.tabLoadingGroup = null;
      renderSearch();
    });
  } else {
    resultFeedback.search.status = 'normal';
    renderSearch();
  }
}

function renderSearch() {
  const el = document.getElementById('screen-search');
  const body = state.showSearchHistory ? '' : renderSearchResultsBody();

  const activePlatform = SEARCH_PLATFORMS.find(p => p.id === state.platformSearch) || SEARCH_PLATFORMS[0];
  const shortLabel = state.showOriginalPlatformName ? activePlatform.short : (activePlatform.aliasShort || activePlatform.short);

  const categoryCenterHtml = `
    <div class="search-category-center">
      <div class="unified-tab-track" data-tab-group="searchCategory" role="tablist" aria-label="搜索结果分类">
        <div class="unified-tab-indicator ${state.tabLoadingGroup === 'searchCategory' ? 'loading' : ''}"></div>
        ${SEARCH_CATEGORIES.map(c => `
          <button
            type="button"
            role="tab"
            aria-selected="${state.searchCategory === c.id}"
            class="unified-tab-item ${state.searchCategory === c.id ? 'active' : ''}"
            onclick="switchSearchCategory('${c.id}')"
          >${c.name}</button>
        `).join('')}
      </div>
    </div>
  `;

  el.innerHTML = `
    <div class="search-head">
    <div id="search-source-backdrop" class="search-source-backdrop ${state.searchPlatformDropdownOpen ? 'open' : ''}" onclick="toggleSearchSourceDropdown(false)"></div>
    <div class="search-box-wrap">
      <button class="icon-btn" onclick="closeGlobalSearch()" aria-label="返回上一页">${ICONS.backRounded}</button>
      <div class="search-box">
        <span class="morph-icon" aria-hidden="true">${ICONS.searchRounded(20, 'currentColor')}</span>
        <button id="search-source-trigger" class="search-source-trigger" aria-expanded="${state.searchPlatformDropdownOpen}" aria-controls="search-source-dropdown" onclick="toggleSearchSourceDropdown()">
          <span>${shortLabel}</span>
          ${ICONS.chevronDown}
        </button>
        <input
          class="search-input"
          type="search"
          enterkeyhint="search"
          aria-label="搜索关键词"
          placeholder="搜索歌曲、歌手、专辑或歌单"
          onfocus="syncChromeVisibility()"
          onblur="syncChromeVisibility()"
          oninput="handleSearchInput(this)"
          onkeydown="if(event.key==='Enter' && !event.isComposing){triggerHtmlSearch()}"
        />
        <button class="icon-btn" style="width:30px;height:30px;flex-shrink:0;" ${state.searchKeyword ? '' : 'hidden'} onclick="clearSearchInput()" aria-label="清空关键词">
          ${ICONS.closeRounded}
        </button>
        <button class="icon-btn" style="width:32px;height:32px;flex-shrink:0;color:var(--color-primary);" onclick="triggerHtmlSearch()" aria-label="搜索">
          ${ICONS.searchRounded(18, 'currentColor')}
        </button>
      </div>
      <div id="search-source-dropdown" class="search-source-dropdown ${state.searchPlatformDropdownOpen ? 'open' : ''}">
        <div class="search-source-header">
          <span>选择搜索平台</span>
          <span>点击切换</span>
        </div>
        <div class="search-source-grid">
          ${SEARCH_PLATFORMS.map(p => {
            const isSelected = state.platformSearch === p.id;
            return `
              <button class="search-source-option ${isSelected ? 'active' : ''}" onclick="selectSearchPlatform('${p.id}')">
                <span>${getPlatformDisplayName(p.id)}</span>
                ${isSelected ? `<span class="search-source-check">${ICONS.check}</span>` : ''}
              </button>
            `;
          }).join('')}
        </div>
      </div>
    </div>
      ${state.showSearchHistory ? '' : categoryCenterHtml}
    </div>
    <div id="search-content" class="tab-content-anim">${body}</div>
    <div class="detail-scroll-spacer"></div>
  `;
  el.querySelector('.search-input').value = state.searchKeyword;
  initUnifiedTabIndicators();
  if (state.showSearchHistory) {
    disconnectSearchLoadMoreObserver();
    renderSearchHistory(el.querySelector('#search-content'));
  } else {
    observeSearchLoadMoreTrigger();
  }
}

function handleSearchInput(inputEl) {
  document.getElementById('screen-search').scrollTop = 0;
  const categories = document.querySelector('.search-category-center');
  if (categories) categories.hidden = true;
  state.searchKeyword = inputEl.value;
  if (inputEl.nextElementSibling) inputEl.nextElementSibling.hidden = !inputEl.value;
  if (!state.showSearchHistory) {
    state.showSearchHistory = true;
    disconnectSearchLoadMoreObserver();
  }
  scheduleSearchSuggest(inputEl.value);
}

function clearSearchInput() {
  clearTimeout(searchSuggestState.timer);
  state.searchKeyword = '';
  searchSuggestState.keyword = '';
  searchSuggestState.items = [];
  searchSuggestState.isLoading = false;
  state.showSearchHistory = true;
  disconnectSearchLoadMoreObserver();
  renderSearch();
  document.querySelector('#screen-search .search-input')?.focus();
}

function toggleSearchSourceDropdown(forceState) {
  state.searchPlatformDropdownOpen = typeof forceState === 'boolean'
    ? forceState
    : !state.searchPlatformDropdownOpen;
  const open = state.searchPlatformDropdownOpen;
  document.getElementById('search-source-dropdown')?.classList.toggle('open', open);
  document.getElementById('search-source-trigger')?.setAttribute('aria-expanded', String(open));
  document.getElementById('search-source-backdrop')?.classList.toggle('open', open);
}

function selectSearchPlatform(platformName) {
  state.platformSearch = platformName;
  state.searchPlatformDropdownOpen = false;
  if (!state.showSearchHistory && state.submittedSearch) {
    triggerHtmlSearch();
  } else {
    renderSearch();
  }
}

function triggerHtmlSearch(retry = false) {
  if (retry) {
    if (!state.submittedSearch) return;
    state.searchKeyword = state.submittedSearch.keyword;
    state.platformSearch = state.submittedSearch.platform;
  } else {
    const keyword = state.searchKeyword.trim();
    if (!keyword) return;
    state.searchKeyword = keyword;
    state.submittedSearch = { keyword, platform: state.platformSearch };
    saveSearchHistory([state.submittedSearch, ...searchHistory.filter(entry =>
      entry.keyword !== keyword || entry.platform !== state.platformSearch)].slice(0, 20));
  }
  state.showSearchHistory = false;
  state.searchPlatformDropdownOpen = false;
  document.querySelector('#screen-search .search-input')?.blur();
  resetSearchPagination();
  const searchScreen = document.getElementById('screen-search');
  if (searchScreen) searchScreen.scrollTop = 0;
  requestResult('search', renderSearch, retry, () => {
    if (resultFeedback.search.status === 'normal') {
      populateSearchPage(state.searchCategory, 1);
    }
    renderSearch();
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

function scrollTabItemToCenter(scrollEl, itemEl, smooth = true) {
  if (!scrollEl || !itemEl) return;
  const maxScroll = Math.max(0, scrollEl.scrollWidth - scrollEl.clientWidth);
  const target = Math.max(0, Math.min(maxScroll, itemEl.offsetLeft - (scrollEl.clientWidth - itemEl.offsetWidth) / 2));
  if (smooth) {
    scrollEl.scrollTo({ left: target, behavior: 'smooth' });
  } else {
    scrollEl.scrollLeft = target;
  }
}

let tabLoadingTimer = null;
function switchUnifiedTab(groupKey, nextValue, stateKey, rerenderFn) {
  const track = document.querySelector(`.unified-tab-track[data-tab-group="${groupKey}"]`);
  if (state[stateKey] === nextValue) {
    if (groupKey === 'boardTab' && track && track.parentElement) {
      scrollTabItemToCenter(track.parentElement, track.querySelector('.unified-tab-item.active'), true);
    }
    return;
  }
  if (track) {
    const activeBtn = track.querySelector('.unified-tab-item.active');
    if (activeBtn) {
      state.tabIndicatorPrev[groupKey] = {
        left: activeBtn.offsetLeft,
        width: activeBtn.offsetWidth,
        scrollLeft: track.parentElement ? track.parentElement.scrollLeft : 0
      };
    }
  }
  state[stateKey] = nextValue;
  state.tabLoadingGroup = groupKey;
  clearTimeout(tabLoadingTimer);
  rerenderFn();
  tabLoadingTimer = setTimeout(() => {
    if (state.tabLoadingGroup === groupKey) {
      state.tabLoadingGroup = null;
      document.querySelectorAll(`.unified-tab-track[data-tab-group="${groupKey}"] .unified-tab-indicator`)
        .forEach(ind => ind.classList.remove('loading'));
    }
  }, 650);
}

function initUnifiedTabIndicators() {
  document.querySelectorAll('.unified-tab-track').forEach(track => {
    const groupKey = track.getAttribute('data-tab-group');
    const indicator = track.querySelector('.unified-tab-indicator');
    const activeBtn = track.querySelector('.unified-tab-item.active');
    if (!indicator || !activeBtn) return;

    const prev = state.tabIndicatorPrev[groupKey];
    const targetLeft = activeBtn.offsetLeft;
    const targetWidth = activeBtn.offsetWidth;

    if (prev && track.parentElement) {
      track.parentElement.scrollLeft = prev.scrollLeft || 0;
      indicator.style.transition = 'none';
      indicator.style.width = `${prev.width}px`;
      indicator.style.transform = `translateX(${prev.left}px)`;
      indicator.getBoundingClientRect();
      requestAnimationFrame(() => {
        indicator.style.transition = '';
        indicator.style.width = `${targetWidth}px`;
        indicator.style.transform = `translateX(${targetLeft}px)`;
        if (groupKey === 'boardTab') {
          scrollTabItemToCenter(track.parentElement, activeBtn, true);
        } else {
          activeBtn.scrollIntoView({ behavior: 'smooth', inline: 'nearest', block: 'nearest' });
        }
      });
      delete state.tabIndicatorPrev[groupKey];
    } else {
      indicator.style.transition = 'none';
      indicator.style.width = `${targetWidth}px`;
      indicator.style.transform = `translateX(${targetLeft}px)`;
      requestAnimationFrame(() => {
        indicator.style.transition = '';
      });
    }
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

/* ============================================================
   交互控制
   ============================================================ */
const discovery = document.getElementById('screen-playlist');
new ResizeObserver(() => initUnifiedTabIndicators()).observe(discovery);
document.addEventListener('skinpaint', initUnifiedTabIndicators);
const searchPage = document.getElementById('screen-search');

function searchLaunchButton() {
  return `<button class="icon-btn search-launch" onclick="openGlobalSearch()" aria-label="搜索音乐"><span>${ICONS.searchRounded(20, 'currentColor')}</span></button>`;
}

// 按两个控件的实际边界计算四边距离，标题长度、屏宽改变后仍可原路收回。
function measureSearchCircle(origin) {
  const launch = origin.querySelector('.search-launch').getBoundingClientRect();
  const box = searchPage.querySelector('.search-box').getBoundingClientRect();
  const x = launch.left + launch.width / 2 - box.left;
  // 控制台可在标题滚出视口时打开搜索，此时从对应标题的正常高度展开。
  const y = Math.max(22, launch.top + launch.height / 2 - box.top);
  searchPage.style.setProperty('--circle-x', x + 'px');
  searchPage.style.setProperty('--circle-y', y + 'px');
  searchPage.style.setProperty('--circle-inset',
    [y - 17, box.width - x - 17, box.height - y - 17, x - 17].map(n => n + 'px').join(' '));
}

// 搜索独立于三个主页面，保留来源页面的 DOM、筛选和滚动位置。
let searchOrigin = null;
let originScrollTop = 0;
function openGlobalSearch(focus = true) {
  if (searchOrigin) return;
  closePlatformSheet();
  searchOrigin = document.getElementById('screen-' + state.tab);
  originScrollTop = searchOrigin.scrollTop;
  // 首次进入或换来源时直接定位，收起中再次点击则从当前帧折返。
  if (getComputedStyle(searchPage).visibility === 'hidden') searchPage.classList.add('measuring');
  measureSearchCircle(searchOrigin);
  getComputedStyle(searchPage.querySelector('.search-box'), '::before').left;
  searchPage.classList.remove('measuring');
  searchOrigin.classList.add('search-origin');
  searchOrigin.classList.remove('active');
  searchPage.classList.add('active');
  history.pushState({ globalSearch:true }, '');
  syncChromeVisibility();
  initUnifiedTabIndicators();
  const input = searchPage.querySelector('input');
  if (focus) {
    input.focus({ preventScroll:true });
    input.select();
  }
}

function closeGlobalSearch(fromHistory = false) {
  if (!searchOrigin) return;
  toggleSearchSourceDropdown(false);
  measureSearchCircle(searchOrigin);
  searchPage.classList.remove('active');
  searchPage.querySelector('input')?.blur();
  searchOrigin.classList.add('active');
  const origin = searchOrigin;
  searchOrigin = null;
  const finish = () => {
    if (searchOrigin !== origin) origin.classList.remove('search-origin');
  };
  const hiding = searchPage.getAnimations().find(animation => animation.transitionProperty === 'visibility');
  if (hiding) hiding.finished.then(finish, finish);
  else finish();
  syncChromeVisibility();
  // 聚焦搜索框时迷你条收起，来源列表在末尾可能被浏览器截短。
  origin.scrollTop = originScrollTop;
  if (!fromHistory && history.state?.globalSearch) history.back();
}

function backWithinSearch() {
  if (state.selectedDetailPlaylist) closeDetail();
  else if (state.searchPlatformDropdownOpen) toggleSearchSourceDropdown(false);
  else if (document.activeElement.matches('#screen-search input')) document.activeElement.blur();
  else return false;
  return true;
}
window.addEventListener('popstate', () => {
  if (!searchOrigin) return;
  if (backWithinSearch()) history.pushState({ globalSearch:true }, '');
  else closeGlobalSearch(true);
});
document.addEventListener('keydown', event => {
  if (event.key !== 'Escape' || !searchOrigin || event.isComposing || event.defaultPrevented ||
      document.querySelector('.scrim.active, .full-player.active')) return;
  event.preventDefault();
  if (!backWithinSearch()) closeGlobalSearch();
});

function getSearchOrigin() { return searchOrigin; }
function setSearchHistory(entries) { searchHistory = entries; }

registerGlobals({
  searchHistoryKey,
  searchPagination,
  discovery,
  searchPage,
  readSearchHistory,
  saveSearchHistory,
  getHotKeywordsForPlatform,
  refreshSearchHotKeywords,
  computeLocalSuggestions,
  scheduleSearchSuggest,
  highlightSuggestMatch,
  fillSearchKeywordFromSuggest,
  renderSearchSuggestions,
  requestSearchHistoryClear,
  renderSearchDiscovery,
  renderSearchHistory,
  getSearchQueryKey,
  getSearchPool,
  resetSearchPagination,
  populateSearchPage,
  renderSearchSkeleton,
  searchTrackRowHtml,
  searchPlaylistRowHtml,
  renderSearchFooterHtml,
  renderSearchResultsBody,
  disconnectSearchLoadMoreObserver,
  observeSearchLoadMoreTrigger,
  loadMoreSearchResults,
  switchSearchCategory,
  renderSearch,
  handleSearchInput,
  clearSearchInput,
  toggleSearchSourceDropdown,
  selectSearchPlatform,
  triggerHtmlSearch,
  scrollTabItemToCenter,
  switchUnifiedTab,
  initUnifiedTabIndicators,
  searchLaunchButton,
  measureSearchCircle,
  openGlobalSearch,
  closeGlobalSearch,
  backWithinSearch,
  getSearchOrigin,
  setSearchHistory,
});

export {
  searchHistoryKey,
  searchPagination,
  discovery,
  searchPage,
  readSearchHistory,
  saveSearchHistory,
  getHotKeywordsForPlatform,
  refreshSearchHotKeywords,
  computeLocalSuggestions,
  scheduleSearchSuggest,
  highlightSuggestMatch,
  fillSearchKeywordFromSuggest,
  renderSearchSuggestions,
  requestSearchHistoryClear,
  renderSearchDiscovery,
  renderSearchHistory,
  getSearchQueryKey,
  getSearchPool,
  resetSearchPagination,
  populateSearchPage,
  renderSearchSkeleton,
  searchTrackRowHtml,
  searchPlaylistRowHtml,
  renderSearchFooterHtml,
  renderSearchResultsBody,
  disconnectSearchLoadMoreObserver,
  observeSearchLoadMoreTrigger,
  loadMoreSearchResults,
  switchSearchCategory,
  renderSearch,
  handleSearchInput,
  clearSearchInput,
  toggleSearchSourceDropdown,
  selectSearchPlatform,
  triggerHtmlSearch,
  scrollTabItemToCenter,
  switchUnifiedTab,
  initUnifiedTabIndicators,
  searchLaunchButton,
  measureSearchCircle,
  openGlobalSearch,
  closeGlobalSearch,
  backWithinSearch,
  getSearchOrigin,
  setSearchHistory,
};
