import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

const FAV_SORT_OPTIONS = [
  {
    id: 'manual',
    label: '手动排序',
    shortLabel: '手动',
    desc: '按自定义整理顺序排列',
    icon: '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M4 7h16M4 12h16M4 17h16"/></svg>'
  },
  {
    id: 'title',
    label: '按歌曲名称',
    shortLabel: '歌名',
    desc: '按歌名拼音 / 字母顺序排列',
    icon: '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M9 18V6l10-2v12"/><circle cx="6.5" cy="18" r="2.5"/><circle cx="16.5" cy="16" r="2.5"/></svg>'
  },
  {
    id: 'artist',
    label: '按歌手名称',
    shortLabel: '歌手',
    desc: '按歌手名拼音 / 字母顺序排列',
    icon: '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="8" r="3.6"/><path d="M5.5 19.5c.9-3.2 3.3-4.8 6.5-4.8s5.6 1.6 6.5 4.8"/></svg>'
  },
  {
    id: 'album',
    label: '按专辑名称',
    shortLabel: '专辑',
    desc: '按专辑名拼音 / 字母顺序排列',
    icon: '<svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="8.5"/><circle cx="12" cy="12" r="2.5"/></svg>'
  }
];

const favSortCollator = typeof Intl !== 'undefined' && Intl.Collator
  ? new Intl.Collator('zh-Hans-CN', { sensitivity: 'base', numeric: true })
  : null;

function compareSortText(a, b) {
  const sa = String(a || '').trim();
  const sb = String(b || '').trim();
  if (!sa && !sb) return 0;
  if (!sa) return 1;
  if (!sb) return -1;
  return favSortCollator
    ? favSortCollator.compare(sa, sb)
    : sa.localeCompare(sb, 'zh-Hans-CN', { sensitivity: 'base', numeric: true });
}

function sortFavoriteTracks(tracks, sortBy = state.favSortBy, sortOrder = state.favSortOrder) {
  if (!Array.isArray(tracks) || sortBy === 'manual') return [...tracks];
  const factor = sortOrder === 'desc' ? -1 : 1;
  const keyOf = t => sortBy === 'title' ? t.name : sortBy === 'artist' ? t.artist : t.album;
  return tracks
    .map((track, idx) => ({ track, idx }))
    .sort((a, b) => {
      const ka = String(keyOf(a.track) || '').trim();
      const kb = String(keyOf(b.track) || '').trim();
      // 空主排序字段无论升序还是降序始终沉底
      if (!ka && kb) return 1;
      if (ka && !kb) return -1;
      if (ka && kb) {
        const primary = compareSortText(ka, kb);
        if (primary !== 0) return primary * factor;
      }
      const secondary = compareSortText(a.track.name, b.track.name);
      if (secondary !== 0) return secondary * factor;
      return a.idx - b.idx;
    })
    .map(item => item.track);
}

function getSortedFavoriteTracks(cat = activeFavCategory()) {
  if (state.viewState === 'empty') return [];
  if (isAllFavSelected()) {
    const raw = getAllFavoriteTrackEntries().map(item => item.track);
    return sortFavoriteTracks(raw, state.favSortBy, state.favSortOrder);
  }
  if (!cat) return [];
  const raw = cat.trackIds.map(id => findTrackById(id)).filter(Boolean);
  return sortFavoriteTracks(raw, state.favSortBy, state.favSortOrder);
}

function getFavSortOption(sortBy = state.favSortBy) {
  return FAV_SORT_OPTIONS.find(o => o.id === sortBy) || FAV_SORT_OPTIONS[0];
}

function getFavSortFullLabel() {
  const opt = getFavSortOption();
  if (opt.id === 'manual') return opt.label;
  return `${opt.label}（${state.favSortOrder === 'asc' ? '升序' : '降序'}）`;
}

function renderFavSortSheet() {
  const sheet = document.getElementById('fav-sort-sheet');
  if (!sheet) return;
  sheet.innerHTML = `
    <div class="sheet-handle"></div>
    <div class="fav-sort-head">
      <div>
        <h3 id="fav-sort-sheet-title">排序方式</h3>
        <p>再次点击当前排序维度可切换升 / 降序</p>
      </div>
      <button type="button" class="icon-btn" onclick="closeFavSortSheet()" aria-label="关闭排序选择">${ICONS.closeRounded}</button>
    </div>
    <div class="fav-sort-list" role="radiogroup" aria-label="收藏排序维度">
      ${FAV_SORT_OPTIONS.map(opt => {
        const selected = state.favSortBy === opt.id;
        const isAuto = opt.id !== 'manual';
        const dirText = state.favSortOrder === 'asc' ? '升序 ↑' : '降序 ↓';
        const subText = isAuto && selected
          ? (state.favSortOrder === 'asc' ? '当前升序（A → Z），再次点击切换降序' : '当前降序（Z → A），再次点击切换升序')
          : opt.desc;
        return `
          <button type="button" class="fav-sort-option ${selected ? 'selected' : ''}" role="radio" aria-checked="${selected}" onclick="selectFavSort('${opt.id}')">
            <span class="fav-sort-option-icon">${opt.icon}</span>
            <span class="fav-sort-option-copy">
              <span class="fav-sort-option-title">${opt.label}</span>
              <span class="fav-sort-option-sub">${subText}</span>
            </span>
            <span class="fav-sort-option-right">
              ${selected && isAuto ? `<span class="fav-sort-dir-pill">${dirText}</span>` : ''}
              ${selected ? ICONS.check : ''}
            </span>
          </button>
        `;
      }).join('')}
    </div>
  `;
}

function openFavSortSheet() {
  const scrim = document.getElementById('fav-sort-scrim');
  if (!scrim) return;
  renderFavSortSheet();
  scrim.classList.add('active');
}

function closeFavSortSheet() {
  document.getElementById('fav-sort-scrim')?.classList.remove('active');
}

function selectFavSort(sortBy) {
  if (sortBy === 'manual') {
    state.favSortBy = 'manual';
    state.favSortOrder = 'asc';
    closeFavSortSheet();
    updateFavoritesSortUi();
    updateFavoritesTrackList();
    showProtoToast('已切换为手动排序');
    return;
  }
  if (state.favSortBy === sortBy) {
    state.favSortOrder = state.favSortOrder === 'asc' ? 'desc' : 'asc';
    renderFavSortSheet();
    updateFavoritesSortUi();
    updateFavoritesTrackList();
    showProtoToast(`已切换为${getFavSortFullLabel()}`);
    return;
  }
  state.favSortBy = sortBy;
  state.favSortOrder = 'asc';
  closeFavSortSheet();
  updateFavoritesSortUi();
  updateFavoritesTrackList();
  showProtoToast(`已切换为${getFavSortFullLabel()}`);
}

function resetFavSortToManual() {
  state.favSortBy = 'manual';
  state.favSortOrder = 'asc';
  updateFavoritesSortUi();
  updateFavoritesTrackList();
  showProtoToast('已恢复手动排序');
}

function updateFavoritesSortUi() {
  const btn = document.getElementById('fav-sort-trigger');
  const opt = getFavSortOption();
  const isAuto = opt.id !== 'manual';
  if (btn) {
    btn.classList.toggle('active', isAuto);
    btn.setAttribute('aria-label', `排序方式：${getFavSortFullLabel()}`);
    btn.innerHTML = `${ICONS.sortLines(14)}<span>${opt.shortLabel}</span><span class="fav-sort-dir">${isAuto ? (state.favSortOrder === 'asc' ? '↑' : '↓') : '▾'}</span>`;
  }
  const meta = document.getElementById('fav-toolbar-meta');
  if (meta) {
    const html = favToolbarMetaHtml();
    meta.innerHTML = html;
    meta.hidden = !html;
  }
  const actionBar = document.getElementById('fav-list-action-bar');
  if (actionBar) {
    actionBar.innerHTML = favListActionBarHtml();
  }
}

registerGlobals({
  compareSortText,
  sortFavoriteTracks,
  getSortedFavoriteTracks,
  getFavSortOption,
  getFavSortFullLabel,
  renderFavSortSheet,
  openFavSortSheet,
  closeFavSortSheet,
  selectFavSort,
  resetFavSortToManual,
  updateFavoritesSortUi,
});

export {
  FAV_SORT_OPTIONS,
  compareSortText,
  sortFavoriteTracks,
  getSortedFavoriteTracks,
  getFavSortOption,
  getFavSortFullLabel,
  renderFavSortSheet,
  openFavSortSheet,
  closeFavSortSheet,
  selectFavSort,
  resetFavSortToManual,
  updateFavoritesSortUi,
};
