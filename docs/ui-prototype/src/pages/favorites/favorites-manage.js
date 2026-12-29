import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

let favoriteEdit = null;

function getFavoriteEdit() {
  return favoriteEdit;
}

function setFavoriteEdit(val) {
  favoriteEdit = val;
}

function clearFavoriteEdit() {
  favoriteEdit = null;
}

function openCreateFavCategoryDialog() {
  document.getElementById('dialog-card').innerHTML = `
    <h3 style="margin:0 0 10px;font-size:17px;">新建收藏分组</h3>
    <input id="new-fav-cat-input" class="search-input" style="width:100%;padding:10px 12px;border-radius:10px;background:var(--color-surface-container);margin-bottom:14px;" placeholder="输入分组名称，如：跑步歌单" />
    <div style="display:flex;justify-content:flex-end;gap:8px;">
      <button class="btn-tonal-pill" onclick="closeDialog()">取消</button>
      <button class="btn-primary-pill" style="height:36px;" onclick="submitCreateFavCategory()">创建</button>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
  document.getElementById('new-fav-cat-input')?.focus();
}

function submitCreateFavCategory() {
  const input = document.getElementById('new-fav-cat-input');
  const created = createFavoriteCategory(input?.value || '');
  if (!created) return;
  state.selectedFavCategoryId = created.id;
  closeDialog();
  renderMine();
  if (state.showFavoritesOverlay) renderFavoritesOverlay();
  showProtoToast(`已创建分组「${created.name}」`);
}

function openRenameFavCategoryDialog(catId) {
  const cat = state.favoriteCategories.find(c => c.id === catId);
  if (!cat || cat.isDefault) return;
  document.getElementById('dialog-card').innerHTML = `
    <h3 style="margin:0 0 10px;font-size:17px;">重命名分组</h3>
    <input id="rename-fav-cat-input" class="search-input" style="width:100%;padding:10px 12px;border-radius:10px;background:var(--color-surface-container);margin-bottom:14px;" placeholder="输入新的分组名称" value="${escapeHtml(cat.name)}" />
    <div style="display:flex;justify-content:flex-end;gap:8px;">
      <button class="btn-tonal-pill" onclick="closeDialog()">取消</button>
      <button class="btn-primary-pill" style="height:36px;" onclick="submitRenameFavCategory('${cat.id}')">保存</button>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
  document.getElementById('rename-fav-cat-input')?.focus();
}

function submitRenameFavCategory(catId) {
  const cat = state.favoriteCategories.find(c => c.id === catId);
  const name = (document.getElementById('rename-fav-cat-input')?.value || '').trim();
  if (!cat || !name) return;
  cat.name = name;
  closeDialog();
  renderMine();
  renderFavoritesOverlay();
  showProtoToast(`已重命名为「${name}」`);
}

function confirmDeleteFavCategory(catId) {
  const cat = state.favoriteCategories.find(c => c.id === catId);
  if (!cat || cat.isDefault) return;
  showActionDialog('删除分组', '确定要删除「' + cat.name + '」吗？该分组内的歌曲关联将被移除。',
    `<button class="btn-primary-pill fav-danger" onclick="closeDialog();deleteFavCategory('${catId}')">删除</button>`);
}

function deleteFavCategory(catId) {
  const cat = state.favoriteCategories.find(c => c.id === catId);
  if (!cat || cat.isDefault) return;
  state.favoriteCategories = state.favoriteCategories.filter(c => c.id !== catId);
  if (state.selectedFavCategoryId === catId) state.selectedFavCategoryId = globalThis.FAV_ALL_ID || '__all__';
  syncFavoriteIdsFromCategories();
  renderAll();
  showProtoToast(`已删除分组「${cat.name}」`);
}

function showResultDialog(title, message) {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <div role="alertdialog" aria-modal="true" aria-labelledby="result-title" aria-describedby="result-message">
      <h3 id="result-title">${escapeHtml(title)}</h3>
      <p class="fav-caption" id="result-message">${escapeHtml(message)}</p>
      <div class="fav-actions">
        <button class="btn-primary-pill" onclick="closeDialog()">确认</button>
      </div>
    </div>`;
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function showActionDialog(title, caption, actions, choices = '') {
  const card = document.getElementById('dialog-card');
  document.getElementById('proto-toast')?.classList.remove('show');
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="action-dialog-title">
      <h3 id="action-dialog-title">${escapeHtml(title)}</h3>
      <p class="fav-caption">${escapeHtml(caption)}</p>
      ${choices}
      <div class="fav-actions">
        <button class="text-action-btn" onclick="closeDialog()">取消</button>
        ${actions}
      </div>
    </div>`;
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function openFavoriteManagement() {
  const cat = activeFavCategory();
  if (!cat) {
    openGroupMenu();
    return;
  }
  const isAutoSort = state.favSortBy !== 'manual';
  showActionDialog('管理曲目', `${cat.name} · ${cat.trackIds.length} 首`, '', `
    <button class="fav-choice" onclick="startFavoriteEdit('order')">
      <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" aria-hidden="true"><path d="M7 20V4m-4 4 4-4 4 4m6-4v16m-4-4 4 4 4-4"/></svg>
      <span class="fav-choice-copy">
        <span>调整曲目顺序</span>
        ${isAutoSort ? `<span class="fav-choice-sub">当前为「${getFavSortFullLabel()}」，进入后将切回手动排序</span>` : ''}
      </span>
    </button>
    <button class="fav-choice fav-remove-choice" onclick="startFavoriteEdit('remove')">${ICONS.trashRounded}批量移除</button>`);
}

function restoreTrackSnapshots(trackId, snapshots) {
  snapshots.forEach(({ catId, index }) => {
    const cat = state.favoriteCategories.find(c => c.id === catId);
    if (!cat || cat.trackIds.includes(trackId)) return;
    const insertAt = Math.max(0, Math.min(index, cat.trackIds.length));
    cat.trackIds.splice(insertAt, 0, trackId);
  });
  syncFavoriteIdsFromCategories();
  renderAll();
}

function removeTrackFromCurrentFavCategory(trackId) {
  const cat = activeFavCategory();
  if (!cat) return;
  const index = cat.trackIds.indexOf(trackId);
  if (index < 0) return;
  cat.trackIds.splice(index, 1);
  syncFavoriteIdsFromCategories();
  renderAll();
  showProtoToast(`已从「${cat.name}」移除`, {
    label: '撤销',
    onClick: () => restoreTrackSnapshots(trackId, [{ catId: cat.id, index }])
  });
}

function executeRemoveTrackFromAllFavorites(trackId, snapshots) {
  snapshots.forEach(({ catId }) => {
    const cat = state.favoriteCategories.find(c => c.id === catId);
    if (!cat) return;
    cat.trackIds = cat.trackIds.filter(id => id !== trackId);
  });
  syncFavoriteIdsFromCategories();
  renderAll();
  const label = snapshots.length === 1
    ? `已从「${snapshots[0].catName}」移除`
    : `已从 ${snapshots.length} 个分组移除收藏`;
  showProtoToast(label, {
    label: '撤销',
    onClick: () => restoreTrackSnapshots(trackId, snapshots)
  });
}

function requestRemoveTrackFromAllFavorites(trackId) {
  const track = findTrackById(trackId);
  const snapshots = state.favoriteCategories
    .map(cat => ({ catId: cat.id, catName: cat.name, index: cat.trackIds.indexOf(trackId) }))
    .filter(item => item.index >= 0);
  if (snapshots.length === 0) return;
  if (snapshots.length === 1) {
    executeRemoveTrackFromAllFavorites(trackId, snapshots);
    return;
  }
  const names = snapshots.map(s => s.catName).join('、');
  const card = document.getElementById('dialog-card');
  document.getElementById('proto-toast')?.classList.remove('show');
  card.innerHTML = `
    <div role="dialog" aria-modal="true" aria-labelledby="action-dialog-title">
      <h3 id="action-dialog-title">移除收藏？</h3>
      <p class="fav-caption">《${escapeHtml(track?.name || '')}》同时收藏在「${escapeHtml(names)}」等 ${snapshots.length} 个分组中，确定从全部收藏移除吗？</p>
      <div class="fav-actions">
        <button class="text-action-btn" onclick="closeDialog()">取消</button>
        <button class="text-action-btn" onclick="closeDialog();openFavoriteCategoryPicker('${trackId}')">调整分组</button>
        <button class="btn-primary-pill fav-danger" id="confirm-remove-all-fav-btn">全部移除</button>
      </div>
    </div>`;
  const confirmBtn = document.getElementById('confirm-remove-all-fav-btn');
  if (confirmBtn) {
    confirmBtn.onclick = () => {
      closeDialog();
      executeRemoveTrackFromAllFavorites(trackId, snapshots);
    };
  }
  document.getElementById('dialog-scrim').classList.add('active');
  card.querySelector('button').focus();
}

function startAllFavoritesBatchRemove() {
  const sorted = getSortedFavoriteTracks(null);
  const query = (state.favoritesSearchQuery || '').trim();
  const targetTracks = query ? filterTracksByQuery(sorted, query) : sorted;
  if (targetTracks.length === 0) return;
  favoriteEdit = {
    mode: 'remove',
    scope: 'all',
    categoryId: '__all__',
    query,
    ids: targetTracks.map(t => t.id),
    selected: new Set()
  };
  renderFavoritesOverlay();
}

function startFavoriteEdit(mode) {
  closeDialog();
  const cat = activeFavCategory();
  if (mode === 'order' && state.favSortBy !== 'manual') {
    state.favSortBy = 'manual';
    state.favSortOrder = 'asc';
    showProtoToast('已切回手动排序，调整并保存后应用新顺序');
  }
  favoriteEdit = { mode, scope: 'category', categoryId: cat.id, query: '', ids: [...cat.trackIds], selected: new Set() };
  renderFavoritesOverlay();
}

function finishFavoriteEdit(message) {
  favoriteEdit = null;
  renderAll();
  if (message) showProtoToast(message);
}

function moveFavorite(index, step) {
  const { ids } = favoriteEdit;
  const next = index + step;
  if (next < 0 || next >= ids.length) return;
  [ids[index], ids[next]] = [ids[next], ids[index]];
  renderFavoritesOverlay();
  const row = document.querySelectorAll('.fav-edit-row')[next];
  row.scrollIntoView({block:'nearest'});
  const button = row.querySelector(step < 0 ? '.up' : '.down');
  (button.disabled ? row.querySelector('button:enabled') : button).focus({preventScroll:true});
}

function selectFavorites(index, checked) {
  const { ids, selected } = favoriteEdit;
  if (index === null) {
    favoriteEdit.selected = new Set(selected.size === ids.length ? [] : ids);
  } else if (checked) selected.add(ids[index]);
  else selected.delete(ids[index]);
  renderFavoritesOverlay();
  document.querySelectorAll('.fav-edit-row input')[index]?.focus({preventScroll:true});
}

function confirmFavoriteRemoval() {
  if (favoriteEdit?.scope === 'all') {
    showActionDialog(
      `取消收藏 ${favoriteEdit.selected.size} 首曲目？`,
      `将从所有所属分组中取消收藏所选的 ${favoriteEdit.selected.size} 首曲目。`,
      '<button class="btn-primary-pill fav-danger" onclick="closeDialog();commitFavoriteEdit()">移除</button>'
    );
    return;
  }
  const cat = activeFavCategory();
  const action = cat.isDefault ? '将取消这些曲目的默认收藏。' : `将从「${cat.name}」移除所选曲目。`;
  showActionDialog(`移除 ${favoriteEdit.selected.size} 首曲目？`, action + '它们在其他分组中的收藏会保留。',
    '<button class="btn-primary-pill fav-danger" onclick="closeDialog();commitFavoriteEdit()">移除</button>');
}

function commitFavoriteEdit() {
  if (favoriteEdit?.scope === 'all') {
    const selectedIds = Array.from(favoriteEdit.selected);
    const snapshotsByTrack = [];
    selectedIds.forEach(trackId => {
      const snaps = state.favoriteCategories
        .map(cat => ({ catId: cat.id, index: cat.trackIds.indexOf(trackId) }))
        .filter(item => item.index >= 0);
      if (snaps.length > 0) snapshotsByTrack.push({ trackId, snaps });
    });
    const selectedSet = new Set(selectedIds);
    state.favoriteCategories.forEach(cat => {
      cat.trackIds = cat.trackIds.filter(id => !selectedSet.has(id));
    });
    syncFavoriteIdsFromCategories();
    finishFavoriteEdit();
    showProtoToast(`已从全部收藏移除 ${selectedIds.length} 首曲目`, {
      label: '撤销',
      onClick: () => restoreSnapshotsByGroup(snapshotsByTrack)
    });
    return;
  }
  const cat = activeFavCategory();
  const { categoryId, mode, ids, selected } = favoriteEdit;
  if (cat.id !== categoryId || ids.length !== cat.trackIds.length || !cat.trackIds.every(id => ids.includes(id))) {
    finishFavoriteEdit('分组内容已变化，请重新管理');
    return;
  }
  cat.trackIds = mode === 'order' ? ids : ids.filter(id => !selected.has(id));
  syncFavoriteIdsFromCategories();
  finishFavoriteEdit(mode === 'order' ? '已保存曲目顺序' : `已从当前分组移除 ${selected.size} 首曲目`);
}

function renderFavoriteEditor(el, cat) {
  const { mode, scope, query, ids, selected } = favoriteEdit;
  const isAllScope = scope === 'all';
  const order = mode === 'order';
  const enabled = order ? ids.some((id, i) => cat?.trackIds[i] !== id) : selected.size > 0;
  const scroll = el.querySelector('.fav-edit-list')?.scrollTop || 0;
  const rows = ids.map((id, i) => {
    const track = findTrackById(id);
    if (!track) return '';
    const name = escapeHtml(maybeLong(track.name));
    const groupBadge = isAllScope && typeof getTrackFavGroupBadge === 'function' ? getTrackFavGroupBadge(id) : '';
    const subtitle = escapeHtml(
      track.artist + (track.album ? ` · ${track.album}` : '') + (groupBadge ? ` · ${groupBadge}` : '')
    );
    const label = `${name}，${escapeHtml(track.artist + ' · ' + getPlatformDisplayName(track.platform))}`;
    const corner = typeof platformCornerBadgeHtml === 'function' ? platformCornerBadgeHtml(track.platform) : '';
    const meta = coverHtml(track.grad, 'track-cover', corner, track) + `
      <div class="track-meta"><div class="track-title">${name}</div>
        <span class="track-sub">${subtitle}</span>
      </div>`;
    if (!order) return `<label class="fav-edit-row">
      <input type="checkbox" aria-label="选择${label}" ${selected.has(id) ? 'checked' : ''} onchange="selectFavorites(${i},this.checked)">${meta}
    </label>`;
    return `<div class="fav-edit-row">${meta}
      <button class="icon-btn up" aria-label="上移${label}" ${i === 0 ? 'disabled' : ''} onclick="moveFavorite(${i},-1)"><span style="transform:rotate(90deg)">${ICONS.backRounded}</span></button>
      <button class="icon-btn down" aria-label="下移${label}" ${i === ids.length-1 ? 'disabled' : ''} onclick="moveFavorite(${i},1)"><span style="transform:rotate(-90deg)">${ICONS.backRounded}</span></button>
    </div>`;
  }).join('');
  const headTitle = isAllScope ? '全部收藏' : (cat?.name || '');
  const headCaption = order
    ? '使用上移、下移按钮，保存后应用新顺序。'
    : isAllScope
      ? (query
        ? `搜索「${escapeHtml(query)}」匹配 ${ids.length} 首 · 将从所有所属分组中取消收藏。`
        : '将从所有所属分组中取消收藏。')
      : '只从当前分组移除，其他分组中的收藏会保留。';
  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="finishFavoriteEdit()" aria-label="取消管理">${ICONS.backRounded}</button>
      <strong style="flex:1">${order ? '调整曲目顺序' : '批量移除'}</strong>
      ${order ? '' : `<button class="text-action-btn" onclick="selectFavorites(null)">${selected.size === ids.length ? '取消全选' : '全选'}</button>`}
    </div>
    <div class="fav-edit-head">
      <h2 class="page-title" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(headTitle)}</h2>
      <p class="fav-caption">${headCaption}</p>
    </div>
    <div class="overlay-scroll fav-edit-list">${rows}</div>
    <div class="fav-actions fav-edit-footer">
      <button class="text-action-btn" onclick="finishFavoriteEdit()">取消</button>
      <button class="btn-primary-pill ${order ? '' : 'fav-danger'}" ${enabled ? '' : 'disabled'}
        onclick="${order ? 'commitFavoriteEdit()' : 'confirmFavoriteRemoval()'}">${order ? '保存顺序' : '移除所选' + (selected.size ? `（${selected.size}）` : '')}</button>
    </div>`;
  el.querySelector('.fav-edit-list').scrollTop = scroll;
}

document.addEventListener('keydown', event => {
  if (event.key !== 'Escape') return;
  if (document.getElementById('fav-sort-scrim')?.classList.contains('active')) closeFavSortSheet();
  else if (document.querySelector('#dialog-scrim.active #action-dialog-title')) closeDialog();
  else if (state.showFavoritesOverlay && favoriteEdit && !document.querySelector('.scrim.active') && !state.isFullPlayerOpen) finishFavoriteEdit();
});

const DEDUPE_QUALITY_RANK = { '24bit': 3, 'SQ': 2, 'HQ': 1 };

function normalizeDedupeTitle(name) {
  return (name || '')
    .toLowerCase()
    .replace(/\s*[（(][^）)]*[）)]\s*$/g, '')
    .replace(/[\s·\-_.,，。!?！？'"“”‘’]/g, '');
}

function normalizeDedupeArtist(artist) {
  return (artist || '')
    .toLowerCase()
    .replace(/[\s·/,，&]+/g, '');
}

function pickRecommendedKeepId(entries) {
  if (!entries.length) return null;
  let best = entries[0];
  let bestQuality = DEDUPE_QUALITY_RANK[best.track.quality] || 0;
  let bestCatCount = best.categoryIds.length;
  for (let i = 1; i < entries.length; i++) {
    const cur = entries[i];
    const q = DEDUPE_QUALITY_RANK[cur.track.quality] || 0;
    const c = cur.categoryIds.length;
    if (q > bestQuality || (q === bestQuality && c > bestCatCount)) {
      best = cur;
      bestQuality = q;
      bestCatCount = c;
    }
  }
  return best.track.id;
}

function findDuplicateFavoriteGroups() {
  const entries = getAllFavoriteTrackEntries();
  const buckets = new Map();
  entries.forEach(entry => {
    const titleKey = normalizeDedupeTitle(entry.track.name);
    const artistKey = normalizeDedupeArtist(entry.track.artist);
    if (!titleKey) return;
    const key = `${titleKey}::${artistKey}`;
    if (!buckets.has(key)) buckets.set(key, []);
    buckets.get(key).push(entry);
  });
  const groups = [];
  buckets.forEach((groupEntries, key) => {
    if (groupEntries.length < 2) return;
    const first = groupEntries[0].track;
    groups.push({
      key,
      displayTitle: (first.name || '').replace(/\s*[（(][^）)]*[）)]\s*$/g, '') || first.name,
      displayArtist: first.artist,
      recommendedKeepId: pickRecommendedKeepId(groupEntries),
      entries: groupEntries
    });
  });
  return groups;
}

function openFavoriteDedupe() {
  const groups = findDuplicateFavoriteGroups();
  if (groups.length === 0) {
    showProtoToast('收藏很整洁，未发现重复歌曲');
    return;
  }
  favoriteEdit = {
    mode: 'dedupe',
    groups,
    selected: new Set()
  };
  renderFavoritesOverlay();
}

function smartSelectDuplicateFavorites() {
  if (favoriteEdit?.mode !== 'dedupe') return;
  if (favoriteEdit.selected.size > 0) {
    favoriteEdit.selected.clear();
  } else {
    const next = new Set();
    favoriteEdit.groups.forEach(group => {
      group.entries.forEach(entry => {
        if (entry.track.id !== group.recommendedKeepId) {
          next.add(entry.track.id);
        }
      });
    });
    favoriteEdit.selected = next;
  }
  renderFavoritesOverlay();
}

function toggleDuplicateTrackSelection(trackId, checked) {
  if (favoriteEdit?.mode !== 'dedupe') return;
  if (checked) favoriteEdit.selected.add(trackId);
  else favoriteEdit.selected.delete(trackId);
  renderFavoritesOverlay();
}

function confirmFavoriteDedupeRemoval() {
  if (favoriteEdit?.mode !== 'dedupe' || favoriteEdit.selected.size === 0) return;
  const count = favoriteEdit.selected.size;
  const fullySelectedGroups = favoriteEdit.groups.filter(g =>
    g.entries.every(e => favoriteEdit.selected.has(e.track.id))
  ).length;
  const warning = fullySelectedGroups > 0
    ? `注意：有 ${fullySelectedGroups} 组重复歌曲已全部勾选，移除后将不再保留。`
    : '将从所有所属分组中取消收藏所选的重复歌曲。';
  showActionDialog(
    `移除 ${count} 首重复歌曲？`,
    warning,
    '<button class="btn-primary-pill fav-danger" onclick="closeDialog();commitFavoriteDedupeRemoval()">移除</button>'
  );
}

function restoreSnapshotsByGroup(snapshotsByTrack) {
  const byCat = new Map();
  snapshotsByTrack.forEach(({ trackId, snaps }) => {
    snaps.forEach(({ catId, index }) => {
      if (!byCat.has(catId)) byCat.set(catId, []);
      byCat.get(catId).push({ index, trackId });
    });
  });
  byCat.forEach((items, catId) => {
    const cat = state.favoriteCategories.find(c => c.id === catId);
    if (!cat) return;
    items.sort((a, b) => a.index - b.index).forEach(({ index, trackId }) => {
      if (cat.trackIds.includes(trackId)) return;
      const insertAt = Math.max(0, Math.min(index, cat.trackIds.length));
      cat.trackIds.splice(insertAt, 0, trackId);
    });
  });
  syncFavoriteIdsFromCategories();
  renderAll();
}

function commitFavoriteDedupeRemoval() {
  if (favoriteEdit?.mode !== 'dedupe') return;
  const selectedIds = Array.from(favoriteEdit.selected);
  const snapshotsByTrack = [];
  selectedIds.forEach(trackId => {
    const snaps = state.favoriteCategories
      .map(cat => ({ catId: cat.id, index: cat.trackIds.indexOf(trackId) }))
      .filter(item => item.index >= 0);
    if (snaps.length > 0) snapshotsByTrack.push({ trackId, snaps });
  });
  const selectedSet = new Set(selectedIds);
  state.favoriteCategories.forEach(cat => {
    cat.trackIds = cat.trackIds.filter(id => !selectedSet.has(id));
  });
  syncFavoriteIdsFromCategories();
  finishFavoriteEdit();
  showProtoToast(`已清理 ${selectedIds.length} 首重复歌曲`, {
    label: '撤销',
    onClick: () => restoreSnapshotsByGroup(snapshotsByTrack)
  });
}

function renderFavoriteDedupe(el) {
  const { groups, selected } = favoriteEdit;
  const totalCount = groups.reduce((acc, g) => acc + g.entries.length, 0);
  const scroll = el.querySelector('.fav-dedupe-list')?.scrollTop || 0;
  const groupsHtml = groups.map(group => {
    const rowsHtml = group.entries.map(entry => {
      const track = entry.track;
      const isKeep = track.id === group.recommendedKeepId;
      const isChecked = selected.has(track.id);
      const badgeCls = track.quality === 'HQ' ? 'quality-badge neutral' : 'quality-badge';
      const corner = typeof platformCornerBadgeHtml === 'function' ? platformCornerBadgeHtml(track.platform) : '';
      const groupBadge = entry.categoryNames.length === 1
        ? entry.categoryNames[0]
        : `${entry.categoryNames[0]} 等${entry.categoryNames.length}个`;
      return `
        <label class="fav-dedupe-row ${isChecked ? 'checked' : ''}">
          <input type="checkbox" ${isChecked ? 'checked' : ''} onchange="toggleDuplicateTrackSelection('${track.id}', this.checked)" aria-label="选择 ${escapeHtml(track.name)}（${escapeHtml(getPlatformDisplayName(track.platform))}）" />
          <button type="button" class="fav-dedupe-cover-btn" onclick="event.preventDefault();event.stopPropagation();playTrack('${track.id}')" aria-label="试听 ${escapeHtml(track.name)}" title="点击试听">
            ${coverHtml(track.grad, 'track-cover', corner, track)}
          </button>
          <div class="track-meta">
            <div class="fav-dedupe-title-row">
              <span class="track-title">${escapeHtml(maybeLong(track.name))}</span>
              ${isKeep ? '<span class="fav-keep-tag">建议保留</span>' : ''}
            </div>
            <div class="fav-dedupe-meta-row">
              <span class="${badgeCls}">${escapeHtml(track.quality)}</span>
              <span class="track-sub">${escapeHtml(track.duration)}${track.album ? ` · ${escapeHtml(track.album)}` : ''}</span>
              <span class="fav-group-tag">${escapeHtml(groupBadge)}</span>
            </div>
          </div>
        </label>
      `;
    }).join('');
    return `
      <div class="fav-dedupe-group">
        <div class="fav-dedupe-group-head">
          <span class="fav-dedupe-group-title">${escapeHtml(group.displayTitle)} · ${escapeHtml(group.displayArtist)}</span>
          <span class="fav-dedupe-group-count">${group.entries.length} 首</span>
        </div>
        ${rowsHtml}
      </div>
    `;
  }).join('');

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="finishFavoriteEdit()" aria-label="取消清理">${ICONS.backRounded}</button>
      <strong style="flex:1">清理重复歌曲</strong>
      <button type="button" class="text-action-btn" onclick="smartSelectDuplicateFavorites()">${selected.size > 0 ? '清空选择' : '智能勾选'}</button>
    </div>
    <div class="fav-edit-head">
      <h2 class="page-title" style="font-size:22px;line-height:28px;">发现 ${groups.length} 组疑似重复（共 ${totalCount} 首）</h2>
      <p class="fav-caption">每组建议保留 1 首。点击封面可试听辨别版本，移除后将从所有所属分组取消收藏。</p>
    </div>
    <div class="overlay-scroll fav-dedupe-list">${groupsHtml}</div>
    <div class="fav-actions fav-edit-footer">
      <button type="button" class="text-action-btn" onclick="finishFavoriteEdit()">取消</button>
      <button type="button" class="btn-primary-pill fav-danger" ${selected.size > 0 ? '' : 'disabled'} onclick="confirmFavoriteDedupeRemoval()">移除所选${selected.size ? `（${selected.size}）` : ''}</button>
    </div>
  `;
  el.querySelector('.fav-dedupe-list').scrollTop = scroll;
}

function openGroupMenu() {
  const entries = state.favoriteCategories.map(cat => {
    const name = escapeHtml(cat.name);
    return `<div class="group-entry">
      <button class="group-name" aria-current="${cat.id === activeFavCategory()?.id}"
        onclick="closeDialog();openLibraryGroup('${cat.id}')">
        <span>${name}</span><small>${cat.trackIds.length} 首${cat.isDefault ? ' · 默认分组' : ''}</small>
      </button>
      ${cat.isDefault ? '' : `
        <button class="icon-btn" aria-label="重命名分组 · ${name}" title="重命名分组" onclick="openRenameFavCategoryDialog('${cat.id}')">${ICONS.editRounded}</button>
        <button class="icon-btn" aria-label="删除分组 · ${name}" title="删除分组" onclick="confirmDeleteFavCategory('${cat.id}')">${ICONS.trashRounded}</button>`}
    </div>`;
  }).join('');
  const search = state.favoriteCategories.length > 6
    ? '<input type="search" class="group-filter" placeholder="搜索分组" aria-label="搜索收藏分组">' : '';
  showActionDialog('管理分组', '',
    '<button class="btn-primary-pill" onclick="openCreateFavCategoryDialog()">新建分组</button>',
    `${search}<div class="group-list">${entries}</div><p class="fav-caption" role="status" hidden>未找到相关分组</p>`);
  const input = document.querySelector('#dialog-card .group-filter');
  if (!input) return;
  const list = input.nextElementSibling;
  input.oninput = () => {
    const query = input.value.trim().toLowerCase();
    for (const row of list.children) {
      row.hidden = !row.querySelector('.group-name span').textContent.toLowerCase().includes(query);
    }
    list.scrollTop = 0;
    list.nextElementSibling.hidden = Boolean(list.querySelector('.group-entry:not([hidden])'));
  };
}

registerGlobals({
  getFavoriteEdit,
  setFavoriteEdit,
  clearFavoriteEdit,
  openCreateFavCategoryDialog,
  submitCreateFavCategory,
  openRenameFavCategoryDialog,
  submitRenameFavCategory,
  confirmDeleteFavCategory,
  deleteFavCategory,
  showResultDialog,
  showActionDialog,
  openFavoriteManagement,
  removeTrackFromCurrentFavCategory,
  requestRemoveTrackFromAllFavorites,
  startAllFavoritesBatchRemove,
  startFavoriteEdit,
  finishFavoriteEdit,
  moveFavorite,
  selectFavorites,
  confirmFavoriteRemoval,
  commitFavoriteEdit,
  renderFavoriteEditor,
  openFavoriteDedupe,
  smartSelectDuplicateFavorites,
  toggleDuplicateTrackSelection,
  confirmFavoriteDedupeRemoval,
  commitFavoriteDedupeRemoval,
  renderFavoriteDedupe,
  openGroupMenu,
});

export {
  getFavoriteEdit,
  setFavoriteEdit,
  clearFavoriteEdit,
  openCreateFavCategoryDialog,
  submitCreateFavCategory,
  openRenameFavCategoryDialog,
  submitRenameFavCategory,
  confirmDeleteFavCategory,
  deleteFavCategory,
  showResultDialog,
  showActionDialog,
  openFavoriteManagement,
  removeTrackFromCurrentFavCategory,
  requestRemoveTrackFromAllFavorites,
  startAllFavoritesBatchRemove,
  startFavoriteEdit,
  finishFavoriteEdit,
  moveFavorite,
  selectFavorites,
  confirmFavoriteRemoval,
  commitFavoriteEdit,
  renderFavoriteEditor,
  openFavoriteDedupe,
  smartSelectDuplicateFavorites,
  toggleDuplicateTrackSelection,
  confirmFavoriteDedupeRemoval,
  commitFavoriteDedupeRemoval,
  renderFavoriteDedupe,
  openGroupMenu,
};
