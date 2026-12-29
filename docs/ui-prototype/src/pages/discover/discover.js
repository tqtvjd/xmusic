import './discover.css';
import { syncMarket } from './market.js';
import { homeScene } from '../../components/HomeScene.js';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLATFORM_DISCOVER_CONFIG, PLAYLISTS, playlistArt } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

/* ============================================================
   各页面渲染
   ============================================================ */
function renderPlaylistSkeleton() {
  const count = state.playlistCols * 3;
  const radius = state.playlistCols === 4 ? 12 : state.playlistCols === 3 ? 14 : 18;
  return `<div class="skeleton feature-placeholder"></div>
    <div class="collection-heading" style="height:44px;"><div class="skeleton" style="width:76px;height:18px;"></div></div>
    <div class="playlist-grid cols-${state.playlistCols}">${Array.from({ length: count }, () => `
    <div>
      <div class="skeleton" style="width:100%;aspect-ratio:1/1;border-radius:${radius}px;"></div>
      <div class="skeleton" style="height:13px;width:85%;margin-top:7px;"></div>
    </div>`).join('')}</div>`;
}

function previewCachedError(page, more = false) {
  const result = resultFeedback[page];
  clearTimeout(result.timer);
  result.status = 'normal';
  result.issue = more ? 'more' : 'refresh';
  jumpTo(page);
  const banner = document.querySelector('#screen-' + page + ' .cached-error');
  if (more) banner?.scrollIntoView({block:'center'});
  else document.getElementById('screen-' + page).scrollTop = 0;
}

function cachedErrorHtml(page) {
  const issue = resultFeedback[page].issue;
  if (!issue) return '';
  const message = issue === 'more' ? '更多歌单加载失败。'
    : page === 'playlist' ? '歌单刷新失败，当前显示已缓存的歌单。' : '榜单刷新失败，当前显示已缓存的曲目。';
  return `<div class="cached-error" role="status"><span>${message}</span>
    <button class="text-action-btn" onclick="retryCachedPage('${page}',this)">重试</button></div>`;
}

function retryCachedPage(page, button) {
  const result = resultFeedback[page];
  const more = result.issue === 'more';
  button.disabled = true;
  button.textContent = '重试中…';
  result.timer = setTimeout(() => {
    result.issue = null;
    if (page === 'playlist') renderPlaylist();
    else renderLeaderboardTracks();
    showProtoToast(more ? '已加载更多歌单' : '已刷新');
  }, 650);
}

function requestPlaylist(retry = false) {
  requestResult('playlist', renderPlaylist, retry);
}

// 首张歌单使用独立推荐位，保留原封面与详情转场锚点。
function featuredPlaylist(p, label) {
  const title = escapeHtml(maybeLong(p.name)).replace(' · ', '<br>');
  const cover = coverHtml(p.grad, 'playlist-cover').replace('class="cover ', `data-playlist-cover="${p.id}" class="cover `);
  return `<button class="playlist-feature" style="--feature-cover:${escapeHtml(playlistArt[p.grad])}" onclick="openDetail('${p.id}')">
    <span class="feature-caption">${escapeHtml(label)}歌单${ICONS.chevronRight}</span>
    <strong data-playlist-title="${p.id}">${title}</strong>
    <span class="feature-meta" data-playlist-playcount="${p.id}">${ICONS.headphonesRounded(13)} ${p.playCount} · ${escapeHtml(p.author)}</span>
    <span class="feature-record" aria-hidden="true">${cover}</span>
  </button>`;
}

function collectionHeading(title) {
  const cols = state.playlistCols;
  const next = cols === 4 ? 2 : cols + 1;
  const cells = Array.from({length:cols}, (_,i) => `<rect x="${i*6}" width="4.5" height="7" rx="1"/><rect x="${i*6}" y="9" width="4.5" height="7" rx="1"/>`).join('');
  return `<div class="collection-heading">
    <h3>${escapeHtml(title)}</h3>
    <button onclick="setPlaylistCols(${next})" aria-label="当前每行 ${cols} 列，切换到 ${next} 列">
      <svg aria-hidden="true" width="19" height="16" viewBox="0 0 ${cols*6-1.5} 16" fill="currentColor">${cells}</svg>
      ${cols} 列
    </button>
  </div>`;
}

function renderPlaylist() {
  const el = document.getElementById('screen-playlist');
  const colsCls = `cols-${state.playlistCols}`;
  const cfg = PLATFORM_DISCOVER_CONFIG[state.platformPlaylist] || PLATFORM_DISCOVER_CONFIG['网易云音乐'];
  const activeSort = cfg.sorts.some(s => s.id === state.sortPlaylist) ? state.sortPlaylist : cfg.sorts[0].id;
  const sortObj = cfg.sorts.find(s => s.id === activeSort) || cfg.sorts[0];
  const tagActive = state.playlistTag && state.playlistTag !== '默认';

  let body;
  if (resultFeedback.playlist.status !== 'normal') {
    body = renderResultFeedback('playlist');
  } else {
    const iconSize = state.playlistCols === 4 ? 10 : state.playlistCols === 3 ? 11 : 12;
    const issue = resultFeedback.playlist.issue;
    const playlists = issue === 'more' ? PLAYLISTS.slice(0, 4) : PLAYLISTS;
    const gridOnly = el.closest('#phone').dataset.featureLayout === 'grid';
    body = (gridOnly ? '' : featuredPlaylist(playlists[0], sortObj.name)) +
      collectionHeading(gridOnly ? sortObj.name + '歌单' : '更多歌单') +
      `<div class="playlist-grid ${colsCls}">${playlists.slice(gridOnly ? 0 : 1).map(p => `
      <button class="playlist-card" onclick="openDetail('${p.id}')">
        ${coverHtml(p.grad, 'playlist-cover', `<span class="play-count-badge" data-playlist-playcount="${p.id}">${ICONS.headphonesRounded(iconSize)}<span>${p.playCount}</span></span>`).replace('class="cover ', `data-playlist-cover="${p.id}" class="cover `)}
        <div class="playlist-name" data-playlist-title="${p.id}">${escapeHtml(maybeLong(p.name))}</div>
        <div class="playlist-author">${escapeHtml(p.author)}</div>
      </button>
    `).join('')}</div>`;
  }

  const sortHtml = cfg.sorts.length > 1
    ? `<div class="unified-tab-scroll" style="flex:1;min-width:0;">
        <div class="unified-tab-track" data-tab-group="playlistSort">
          <div class="unified-tab-indicator ${state.tabLoadingGroup === 'playlistSort' ? 'loading' : ''}"></div>
          ${cfg.sorts.map(s => `<button class="unified-tab-item ${activeSort === s.id ? 'active' : ''}" onclick="switchUnifiedTab('playlistSort', '${s.id}', 'sortPlaylist', requestPlaylist)">${s.name}</button>`).join('')}
        </div>
      </div>`
    : `<span style="font-size:13px;font-weight:600;color:var(--color-on-surface-variant);flex:1;">${sortObj.name}歌单</span>`;

  el.innerHTML = `
    <div class="home-head discover-head">
      ${homeScene}
      <div class="page-header">
        <h2 class="page-title">发现</h2>
        ${searchLaunchButton()}
        ${platformPopupHtml('playlist', state.platformPlaylist)}
      </div>
    <div class="filter-toolbar">
      ${sortHtml}
      ${tagActive && document.documentElement.classList.contains('tag-clear-preview') ? `
      <div class="tag-filter-btn active tag-split ${state.playlistTag.length <= 2 ? 'short-tag' : ''}">
        <button aria-label="更换筛选分类，当前为${state.playlistTag}" onclick="openTagSheet()"><span>${state.playlistTag}</span></button>
        <button class="tag-clear" aria-label="清除筛选，恢复默认" onclick="selectPlaylistTag('默认', true)">
          <svg width="14" height="14" viewBox="0 0 16 16" aria-hidden="true"><path d="M4 4l8 8M12 4l-8 8" stroke="currentColor" stroke-width="1.7" stroke-linecap="round"/></svg>
        </button>
      </div>` : `
      <button class="tag-filter-btn ${tagActive ? 'active' : ''} ${tagActive && state.playlistTag.length <= 2 ? 'short-tag' : ''}" aria-label="筛选歌单${tagActive ? '，当前为' + state.playlistTag : ''}" onclick="openTagSheet()">
        <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M4 6h16l-6 7.5v5l-4 1.5v-6.5z"/></svg>
        <span>${tagActive ? state.playlistTag : '筛选'}</span>
        ${ICONS.chevronDown}
      </button>`}
    </div>
    </div>
    <div class="tab-content-anim">
      ${resultFeedback.playlist.issue === 'refresh' ? cachedErrorHtml('playlist') : ''}
      ${body}
      ${resultFeedback.playlist.issue === 'more' ? cachedErrorHtml('playlist') : ''}
    </div>
    <div class="scroll-bottom-spacer"></div>
  `;
  syncMarket();
  initUnifiedTabIndicators();
}

/* 播放前音源引导：与 Android 一致，点击播放且未导入音源时居中弹出 */
function openSourceGuideDialog() {
  document.getElementById('dialog-card').innerHTML = `
    <div class="source-guide-dialog" role="dialog" aria-modal="true" aria-labelledby="source-guide-title">
      <div class="source-guide-icon">${ICONS.sourceImport()}</div>
      <h3 class="source-guide-title" id="source-guide-title">先导入音源，才能开始播放</h3>
      <p class="source-guide-desc">XMusic 是空壳播放器，不内置任何音源。请自行导入兼容 LX 的自定义源脚本（.js），导入后即可解析歌曲并播放。</p>
      <div class="source-guide-actions">
        <button type="button" class="btn-tonal-pill" onclick="closeDialog()">暂不导入</button>
        <button type="button" class="btn-primary-pill" style="height:36px;" onclick="goImportSource()">去导入音源 ${ICONS.arrowRight}</button>
      </div>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
}

function goImportSource() {
  closeDialog();
  switchTab('mine');
  openSettingsOverlay();
  openSourceOverlay();
  setTimeout(focusSourceImport, 120);
}

let sourceImportPulseTimer = null;
function focusSourceImport() {
  const overlay = document.getElementById('overlay-source');
  if (!overlay || !state.showSourceOverlay) return;
  const scroller = overlay.querySelector('.overlay-scroll');
  if (scroller) scroller.scrollTo({ top: 0, behavior: 'smooth' });
  const actions = overlay.querySelector('.import-actions');
  if (!actions) return;
  actions.classList.remove('attention');
  void actions.offsetWidth;
  actions.classList.add('attention');
  clearTimeout(sourceImportPulseTimer);
  sourceImportPulseTimer = setTimeout(() => actions.classList.remove('attention'), 1900);
}

registerGlobals({
  renderPlaylistSkeleton,
  previewCachedError,
  cachedErrorHtml,
  retryCachedPage,
  requestPlaylist,
  renderPlaylist,
  openSourceGuideDialog,
  goImportSource,
  focusSourceImport,
});

export {
  renderPlaylistSkeleton,
  previewCachedError,
  cachedErrorHtml,
  retryCachedPage,
  requestPlaylist,
  renderPlaylist,
  openSourceGuideDialog,
  goImportSource,
  focusSourceImport,
};
