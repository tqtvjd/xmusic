import './favorites.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLAYLISTS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

import './picker-sheet.js';
import './import-playlist-dialog.js';
import { getSortedFavoriteTracks, getFavSortOption, getFavSortFullLabel, closeFavSortSheet } from './favorites-sort.js';
import { getFavoriteEdit, clearFavoriteEdit, renderFavoriteEditor } from './favorites-manage.js';

const FAV_ALL_ID = '__all__';

function isAllFavSelected() {
  return state.selectedFavCategoryId === FAV_ALL_ID;
}

function getAllFavoriteTrackEntries() {
  if (state.viewState === 'empty') return [];
  const byId = new Map();
  state.favoriteCategories.forEach(cat => {
    cat.trackIds.forEach(id => {
      const track = findTrackById(id);
      if (!track) return;
      const existing = byId.get(id);
      if (existing) {
        if (!existing.categoryIds.includes(cat.id)) {
          existing.categoryIds.push(cat.id);
          existing.categoryNames.push(cat.name);
        }
      } else {
        byId.set(id, {
          track,
          categoryIds: [cat.id],
          categoryNames: [cat.name]
        });
      }
    });
  });
  return Array.from(byId.values());
}

function getTrackFavGroupBadge(trackId) {
  const names = state.favoriteCategories
    .filter(c => c.trackIds.includes(trackId))
    .map(c => c.name);
  if (names.length === 0) return '';
  if (names.length === 1) return names[0];
  return `${names[0]} 等${names.length}个`;
}

function activeFavCategory() {
  if (isAllFavSelected()) return null;
  return state.favoriteCategories.find(c => c.id === state.selectedFavCategoryId)
    || state.favoriteCategories[0];
}

function countMatchesInAllFav(query) {
  const q = (query || '').trim();
  if (!q) return 0;
  const allTracks = getAllFavoriteTrackEntries().map(item => item.track);
  return filterTracksByQuery(allTracks, q).length;
}

function countExtraMatchesInOtherFavCategories(query, currentCat) {
  const q = (query || '').trim();
  if (!q || !currentCat) return 0;
  const currentIds = new Set(currentCat.trackIds);
  const otherTracks = getAllFavoriteTrackEntries()
    .filter(item => !currentIds.has(item.track.id))
    .map(item => item.track);
  return filterTracksByQuery(otherTracks, q).length;
}

function filterFavoriteSongListsByQuery(songLists, query) {
  const q = (query || '').trim().toLowerCase();
  if (!q) return songLists;
  return songLists.filter(p =>
    (p.name || '').toLowerCase().includes(q) ||
    (p.author || '').toLowerCase().includes(q)
  );
}

function switchToAllFavoritesKeepSearch() {
  state.selectedFavCategoryId = FAV_ALL_ID;
  state.favTab = 'tracks';
  renderFavoritesOverlay();
  showProtoToast('已切换到全部收藏');
}

function selectFavCategory(catId) {
  state.selectedFavCategoryId = catId;
  renderFavoritesOverlay();
}

function openFavoritesMoreMenu(anchorEl) {
  openAnchoredMenu(anchorEl, '更多收藏操作', `
    <div class="track-more-list">
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openImportPlaylistDialog()">
        ${ICONS.importLink(18)}
        <span>导入外部歌单</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openGroupMenu()">
        ${ICONS.groups}
        <span>管理收藏分组</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openFavoriteDedupe()">
        ${ICONS.trashRounded}
        <span>清理重复歌曲</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openCreateFavCategoryDialog()">
        ${ICONS.plusRounded}
        <span>新建收藏分组</span>
      </button>
    </div>
  `);
}

function favListActionBarHtml() {
  if (state.favTab !== 'tracks' || state.viewState !== 'normal') return '';
  const cat = activeFavCategory();
  const sorted = getSortedFavoriteTracks(cat);
  if (sorted.length === 0) return '';
  const query = (state.favoritesSearchQuery || '').trim();
  const filtered = filterTracksByQuery(sorted, query);
  const playable = query ? filtered : sorted;
  const playLabel = query ? `播放匹配 (${filtered.length})` : `播放全部 (${sorted.length})`;
  const extraOther = !isAllFavSelected() && query && filtered.length > 0
    ? countExtraMatchesInOtherFavCategories(query, cat)
    : 0;
  const isAuto = state.favSortBy !== 'manual';

  return `
    <button type="button" class="play-all-pill" ${playable.length === 0 ? 'disabled' : ''} onclick="playCurrentFavoriteTracks()">${ICONS.playRounded(13)} ${playLabel}</button>
    <div class="fav-action-right">
      ${extraOther > 0
        ? `<button type="button" class="fav-cross-pill" onclick="switchToAllFavoritesKeepSearch()">其他分组 +${extraOther} · 搜全部</button>`
        : isAllFavSelected()
          ? `<button type="button" class="fav-action-link" ${playable.length === 0 ? 'disabled' : ''} onclick="startAllFavoritesBatchRemove()">批量移除</button>`
          : isAuto
            ? `<button type="button" class="fav-action-link primary" onclick="resetFavSortToManual()">恢复手动</button>`
            : `<button type="button" class="fav-action-link" onclick="openFavoriteManagement()">整理</button>`}
    </div>
  `;
}

function playCurrentFavoriteTracks() {
  const cat = activeFavCategory();
  const sorted = getSortedFavoriteTracks(cat);
  const query = (state.favoritesSearchQuery || '').trim();
  const playable = query ? filterTracksByQuery(sorted, query) : sorted;
  if (playable.length) playCollection(playable.map(t => t.id));
}

function favToolbarMetaHtml() {
  if (state.favTab === 'songlists') {
    const query = (state.favoritesSearchQuery || '').trim();
    if (!query) return '';
    const allPl = state.viewState === 'empty' ? [] : PLAYLISTS.filter(p => state.favoriteSongListIds.includes(p.id));
    const matched = filterFavoriteSongListsByQuery(allPl, query);
    return `<span>匹配 ${matched.length} / ${allPl.length} 个歌单</span>`;
  }
  const cat = activeFavCategory();
  const sorted = getSortedFavoriteTracks(cat);
  const query = (state.favoritesSearchQuery || '').trim();
  const filtered = filterTracksByQuery(sorted, query);
  const isAuto = state.favSortBy !== 'manual';
  if (!isAuto && !query) return '';
  const scopeName = isAllFavSelected() ? '全部收藏' : (cat?.name || '当前分组');
  const leftText = query
    ? `${scopeName} · 匹配 ${filtered.length} / ${sorted.length} 首${isAuto ? ` · ${getFavSortFullLabel()}` : ''}`
    : `当前排序：${getFavSortFullLabel()}`;
  const showInlineReset = isAuto && (
    isAllFavSelected()
      ? true
      : (query && countExtraMatchesInOtherFavCategories(query, cat) > 0)
  );
  return `<span>${leftText}</span>${showInlineReset ? `<button type="button" class="fav-sort-reset" onclick="resetFavSortToManual()">恢复手动</button>` : ''}`;
}

function onFavoritesScroll(scrollTop) {
  const toolbar = document.getElementById('fav-sticky-toolbar');
  if (!toolbar) return;
  const scroller = toolbar.closest('.overlay-scroll');
  const stuck = scroller
    ? toolbar.getBoundingClientRect().top <= scroller.getBoundingClientRect().top + 1
    : scrollTop > 96;
  toolbar.classList.toggle('is-stuck', stuck && scrollTop > 4);
}

function handleFavoritesSearchInput(val) {
  state.favoritesSearchQuery = val;
  const clearBtn = document.getElementById('favorites-search-clear-btn');
  if (clearBtn) clearBtn.hidden = !val;
  updateFavoritesTrackList();
  const actionBar = document.getElementById('fav-list-action-bar');
  if (actionBar) actionBar.innerHTML = favListActionBarHtml();
  const meta = document.getElementById('fav-toolbar-meta');
  if (meta) {
    const html = favToolbarMetaHtml();
    meta.innerHTML = html;
    meta.hidden = !html;
  }
}

function clearFavoritesSearch() {
  state.favoritesSearchQuery = '';
  const input = document.getElementById('favorites-filter-input');
  const clearBtn = document.getElementById('favorites-search-clear-btn');
  if (input) { input.value = ''; input.focus(); }
  if (clearBtn) clearBtn.hidden = true;
  updateFavoritesTrackList();
  const actionBar = document.getElementById('fav-list-action-bar');
  if (actionBar) actionBar.innerHTML = favListActionBarHtml();
  const meta = document.getElementById('fav-toolbar-meta');
  if (meta) {
    const html = favToolbarMetaHtml();
    meta.innerHTML = html;
    meta.hidden = !html;
  }
}

function favoritesTrackListHtml() {
  if (state.favTab === 'songlists') {
    const favPlaylists = state.viewState === 'empty' ? [] : PLAYLISTS.filter(p => state.favoriteSongListIds.includes(p.id));
    if (favPlaylists.length === 0) {
      return `<div class="state-box" role="status">
        <div class="state-icon" aria-hidden="true">${ICONS.heartAction(false)}</div>
        <p class="state-title">暂无收藏歌单</p>
        <p class="state-desc">进入任意歌单详情页点击右上角爱心即可收藏歌单</p>
      </div>`;
    }
    const filteredPl = filterFavoriteSongListsByQuery(favPlaylists, state.favoritesSearchQuery);
    if (filteredPl.length === 0) {
      return `<div class="state-box" role="status">
        <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24)}</div>
        <p class="state-title">没有找到匹配的收藏歌单</p>
        <p class="state-desc">换个歌单名或作者关键词试试看。</p>
        <div class="fav-empty-actions">
          <button type="button" class="btn-primary-pill" style="height:36px;padding:0 16px;" onclick="clearFavoritesSearch()">清空搜索</button>
        </div>
      </div>`;
    }
    return filteredPl.map(p => `
      <div class="fav-songlist-row" onclick="openDetail('${p.id}', '${state.platformPlaylist}')">
        ${coverHtml(p.grad, 'track-cover', '')}
        <div style="flex:1;min-width:0;">
          <div class="track-title">${maybeLong(p.name)}</div>
          <div class="track-sub">${p.author} · ${p.playCount} 播放</div>
        </div>
        <button class="icon-btn" style="color:var(--color-primary);" onclick="event.stopPropagation(); toggleFavoriteSongList('${p.id}')" aria-label="取消收藏歌单" title="取消收藏歌单">${ICONS.heartAction(true)}</button>
      </div>
    `).join('');
  }
  const cat = activeFavCategory();
  const sortedTracks = getSortedFavoriteTracks(cat);
  if (state.viewState === 'loading') return renderSkeletonRows(5);
  if (sortedTracks.length === 0) {
    const isAll = isAllFavSelected();
    return `<div class="state-box" role="status">
        <div class="state-icon" aria-hidden="true">
          <svg width="26" height="26" viewBox="0 0 24 24" fill="currentColor" fill-opacity="0.14" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20.2c-.3 0-.6-.1-.8-.3l-6.3-5.9a4.7 4.7 0 0 1 0-6.8 4.6 4.6 0 0 1 6.5 0l.6.6.6-.6a4.6 4.6 0 0 1 6.5 0 4.7 4.7 0 0 1 0 6.8l-6.3 5.9c-.2.2-.5.3-.8.3z"/></svg>
        </div>
        <p class="state-title">${isAll || cat?.isDefault ? '暂无收藏' : '该分组暂无歌曲'}</p>
        <p class="state-desc">${isAll || cat?.isDefault ? '在全屏播放页点亮爱心，收藏的歌曲会出现在这里。' : '在全屏播放页长按爱心，即可将歌曲加入这个分组。'}</p>
      </div>`;
  }
  const filtered = filterTracksByQuery(sortedTracks, state.favoritesSearchQuery);
  if (filtered.length === 0) {
    const allHits = !isAllFavSelected() ? countMatchesInAllFav(state.favoritesSearchQuery) : 0;
    if (allHits > 0) {
      return `<div class="state-box" role="status">
        <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24)}</div>
        <p class="state-title">「${escapeHtml(cat?.name || '当前分组')}」中未找到匹配歌曲</p>
        <p class="state-desc">但在全部收藏中找到了 ${allHits} 首相关歌曲，点击下方可直接查看。</p>
        <div class="fav-empty-actions">
          <button type="button" class="btn-primary-pill" style="height:36px;padding:0 16px;" onclick="switchToAllFavoritesKeepSearch()">在全部收藏中查看 (${allHits} 首)</button>
          <button type="button" class="fav-action-link" onclick="clearFavoritesSearch()">清空搜索</button>
        </div>
      </div>`;
    }
    return `<div class="state-box" role="status">
      <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24)}</div>
      <p class="state-title">没有找到匹配的收藏歌曲</p>
      <p class="state-desc">换个歌名、歌手或专辑关键词试试看。</p>
      <div class="fav-empty-actions">
        <button type="button" class="btn-primary-pill" style="height:36px;padding:0 16px;" onclick="clearFavoritesSearch()">清空搜索</button>
      </div>
    </div>`;
  }
  const showGroupBadge = isAllFavSelected();
  const rowOptions = {
    showPlatformCorner: true,
    favContext: showGroupBadge ? 'all' : 'category'
  };
  return filtered.map((t, i) => trackRowHtml(t, i, true, false, showGroupBadge ? getTrackFavGroupBadge(t.id) : '', rowOptions)).join('');
}

function updateFavoritesTrackList() {
  const box = document.getElementById('favorites-track-list');
  if (box) box.innerHTML = favoritesTrackListHtml();
}

function toggleFavoritesSearch() {
  document.getElementById('favorites-filter-input')?.focus();
}

function renderFavoritesOverlay() {
  const el = document.getElementById('overlay-favorites');
  el.classList.toggle('active', state.showFavoritesOverlay);
  if (!state.showFavoritesOverlay) { clearFavoriteEdit(); return; }

  const cat = activeFavCategory();
  const edit = getFavoriteEdit();
  if (edit && edit.mode === 'dedupe' && state.viewState === 'normal') {
    return renderFavoriteDedupe(el);
  }
  if (edit && (edit.scope === 'all' || (cat && edit.categoryId === cat.id)) && state.viewState === 'normal') {
    return renderFavoriteEditor(el, cat);
  }
  clearFavoriteEdit();

  const isAll = isAllFavSelected();
  const totalUniqueCount = getAllFavoriteTrackEntries().length;
  const favTracks = getSortedFavoriteTracks(cat);
  const favSongLists = state.viewState === 'empty'
    ? []
    : PLAYLISTS.filter(p => state.favoriteSongListIds.includes(p.id));
  const sortOpt = getFavSortOption();
  const isAutoSort = sortOpt.id !== 'manual';
  const showTrackToolbar = state.favTab === 'tracks' && favTracks.length > 0 && state.viewState === 'normal';
  const showSongListToolbar = state.favTab === 'songlists' && favSongLists.length > 0 && state.viewState === 'normal';
  const searchPlaceholder = state.favTab === 'songlists'
    ? '搜索收藏歌单名称或作者'
    : isAll
      ? '搜索全部收藏（歌名、歌手、专辑）'
      : `在「${cat?.name || '当前分组'}」中搜索`;
  const metaHtml = (showTrackToolbar || showSongListToolbar) ? favToolbarMetaHtml() : '';
  const actionBarHtml = showTrackToolbar ? favListActionBarHtml() : '';

  el.innerHTML = `
    <div class="fav-top-bar">
      <button class="icon-btn" onclick="closeFavoritesOverlay()" aria-label="返回我的">${ICONS.backRounded}</button>
      <span class="fav-top-title">我的收藏</span>
      <div class="fav-segmented" role="tablist" aria-label="收藏类型">
        <button type="button" role="tab" aria-selected="${state.favTab === 'tracks'}" class="fav-seg-btn ${state.favTab === 'tracks' ? 'active' : ''}" onclick="state.favTab='tracks';state.favoritesSearchQuery='';renderFavoritesOverlay()">歌曲</button>
        <button type="button" role="tab" aria-selected="${state.favTab === 'songlists'}" class="fav-seg-btn ${state.favTab === 'songlists' ? 'active' : ''}" onclick="state.favTab='songlists';state.favoritesSearchQuery='';renderFavoritesOverlay()">歌单<span class="fav-seg-count">${favSongLists.length}</span></button>
      </div>
      <button class="icon-btn" onclick="openFavoritesMoreMenu(this)" aria-label="更多收藏操作" title="更多操作">${ICONS.moreVert}</button>
    </div>
    <div class="overlay-scroll" onscroll="onFavoritesScroll(this.scrollTop)">
      ${state.favTab === 'tracks' ? `
        <div class="fav-group-strip">
          <div class="fav-chip-row" aria-label="收藏分组">
            <button class="fav-chip ${isAll ? 'selected' : ''}" onclick="selectFavCategory(FAV_ALL_ID)">全部 (${totalUniqueCount})</button>
            ${state.favoriteCategories.map(c => `
              <button class="fav-chip ${!isAll && c.id === cat?.id ? 'selected' : ''}" onclick="selectFavCategory('${c.id}')">${escapeHtml(c.name)} (${c.trackIds.length})</button>
            `).join('')}
            <button class="fav-chip add-inline" onclick="openCreateFavCategoryDialog()" aria-label="新建收藏分组">+ 新建</button>
          </div>
        </div>
      ` : ''}
      ${showTrackToolbar || showSongListToolbar ? `
        <div id="fav-sticky-toolbar" class="fav-sticky-toolbar">
          <div class="pinned-search-bar">
            ${ICONS.searchRounded(16, 'var(--color-on-surface-variant)')}
            <input id="favorites-filter-input" type="text" value="${escapeHtml(state.favoritesSearchQuery)}" placeholder="${escapeHtml(searchPlaceholder)}" aria-label="${escapeHtml(searchPlaceholder)}" oninput="handleFavoritesSearchInput(this.value)" onkeydown="if(event.key==='Escape'){clearFavoritesSearch();this.blur();}" />
            <button id="favorites-search-clear-btn" type="button" class="pinned-search-clear" ${state.favoritesSearchQuery ? '' : 'hidden'} onclick="clearFavoritesSearch()" aria-label="清空搜索">${ICONS.closeRounded}</button>
          </div>
          ${showTrackToolbar ? `
            <button id="fav-sort-trigger" type="button" class="fav-sort-btn ${isAutoSort ? 'active' : ''}" onclick="openFavSortSheet()" aria-label="排序方式：${getFavSortFullLabel()}" title="排序方式">
              ${ICONS.sortLines(14)}<span>${sortOpt.shortLabel}</span><span class="fav-sort-dir">${isAutoSort ? (state.favSortOrder === 'asc' ? '↑' : '↓') : '▾'}</span>
            </button>
          ` : ''}
        </div>
        ${showTrackToolbar ? `<div id="fav-list-action-bar" class="fav-list-action-bar">${actionBarHtml}</div>` : ''}
        <div id="fav-toolbar-meta" class="fav-toolbar-meta" ${metaHtml ? '' : 'hidden'}>${metaHtml}</div>
      ` : ''}
      <div id="favorites-track-list">${favoritesTrackListHtml()}</div>
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
  const selected = el.querySelector('.fav-group-strip .selected');
  if (selected) {
    const row = selected.parentElement;
    row.scrollLeft = Math.max(0, selected.offsetLeft - (row.clientWidth - selected.offsetWidth) / 2);
  }
}

function openFavoritesOverlay(targetCategoryId) {
  if (typeof targetCategoryId === 'string') {
    state.selectedFavCategoryId = targetCategoryId;
  } else if (!state.showFavoritesOverlay) {
    state.selectedFavCategoryId = FAV_ALL_ID;
  }
  state.showFavoritesOverlay = true;
  syncChromeVisibility();
  renderFavoritesOverlay();
}

function previewFavoritesAll() {
  state.viewState = 'normal';
  state.favTab = 'tracks';
  state.favoritesSearchQuery = '';
  openFavoritesOverlay(FAV_ALL_ID);
}

function previewFavoritesAllSearch(keyword) {
  state.viewState = 'normal';
  state.favTab = 'tracks';
  state.favoritesSearchQuery = keyword;
  openFavoritesOverlay(FAV_ALL_ID);
}

function previewFavoritesCrossFallback() {
  state.viewState = 'normal';
  state.favTab = 'tracks';
  state.favoritesSearchQuery = '稻香';
  openFavoritesOverlay('default');
}

function previewFavoritesSongListSearch() {
  state.viewState = 'normal';
  state.favTab = 'songlists';
  state.favoritesSearchQuery = '深夜';
  openFavoritesOverlay(FAV_ALL_ID);
}

function closeFavoritesOverlay() {
  closeFavSortSheet();
  state.showFavoritesOverlay = false;
  state.favoritesSearchOpen = false;
  state.favoritesSearchQuery = '';
  syncChromeVisibility();
  renderFavoritesOverlay();
}

registerGlobals({
  FAV_ALL_ID,
  isAllFavSelected,
  getAllFavoriteTrackEntries,
  getTrackFavGroupBadge,
  activeFavCategory,
  countMatchesInAllFav,
  countExtraMatchesInOtherFavCategories,
  filterFavoriteSongListsByQuery,
  switchToAllFavoritesKeepSearch,
  selectFavCategory,
  openFavoritesMoreMenu,
  favListActionBarHtml,
  playCurrentFavoriteTracks,
  favToolbarMetaHtml,
  onFavoritesScroll,
  handleFavoritesSearchInput,
  clearFavoritesSearch,
  favoritesTrackListHtml,
  updateFavoritesTrackList,
  toggleFavoritesSearch,
  renderFavoritesOverlay,
  openFavoritesOverlay,
  previewFavoritesAll,
  previewFavoritesAllSearch,
  previewFavoritesCrossFallback,
  previewFavoritesSongListSearch,
  closeFavoritesOverlay,
});

export * from './picker-sheet.js';
export * from './import-playlist-dialog.js';
export * from './favorites-sort.js';
export * from './favorites-manage.js';

export {
  FAV_ALL_ID,
  isAllFavSelected,
  getAllFavoriteTrackEntries,
  getTrackFavGroupBadge,
  activeFavCategory,
  countMatchesInAllFav,
  countExtraMatchesInOtherFavCategories,
  filterFavoriteSongListsByQuery,
  switchToAllFavoritesKeepSearch,
  selectFavCategory,
  openFavoritesMoreMenu,
  favListActionBarHtml,
  playCurrentFavoriteTracks,
  favToolbarMetaHtml,
  onFavoritesScroll,
  handleFavoritesSearchInput,
  clearFavoritesSearch,
  favoritesTrackListHtml,
  updateFavoritesTrackList,
  toggleFavoritesSearch,
  renderFavoritesOverlay,
  openFavoritesOverlay,
  previewFavoritesAll,
  previewFavoritesAllSearch,
  previewFavoritesCrossFallback,
  previewFavoritesSongListSearch,
  closeFavoritesOverlay,
};
