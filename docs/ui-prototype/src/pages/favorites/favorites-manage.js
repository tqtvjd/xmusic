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

function startFavoriteEdit(mode) {
  closeDialog();
  const cat = activeFavCategory();
  if (mode === 'order' && state.favSortBy !== 'manual') {
    state.favSortBy = 'manual';
    state.favSortOrder = 'asc';
    showProtoToast('已切回手动排序，调整并保存后应用新顺序');
  }
  favoriteEdit = { mode, categoryId: cat.id, ids: [...cat.trackIds], selected: new Set() };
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
  const cat = activeFavCategory();
  const action = cat.isDefault ? '将取消这些曲目的默认收藏。' : `将从「${cat.name}」移除所选曲目。`;
  showActionDialog(`移除 ${favoriteEdit.selected.size} 首曲目？`, action + '它们在其他分组中的收藏会保留。',
    '<button class="btn-primary-pill fav-danger" onclick="closeDialog();commitFavoriteEdit()">移除</button>');
}

function commitFavoriteEdit() {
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
  const { mode, ids, selected } = favoriteEdit;
  const order = mode === 'order';
  const enabled = order ? ids.some((id, i) => cat.trackIds[i] !== id) : selected.size > 0;
  const scroll = el.querySelector('.fav-edit-list')?.scrollTop || 0;
  const rows = ids.map((id, i) => {
    const track = findTrackById(id);
    const name = escapeHtml(maybeLong(track.name));
    const subtitle = escapeHtml(track.artist + ' · ' + getPlatformDisplayName(track.platform));
    const label = `${name}，${subtitle}`;
    const meta = coverHtml(track.grad, 'track-cover') + `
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
  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="finishFavoriteEdit()" aria-label="取消管理">${ICONS.backRounded}</button>
      <strong style="flex:1">${order ? '调整曲目顺序' : '批量移除'}</strong>
      ${order ? '' : `<button class="text-action-btn" onclick="selectFavorites(null)">${selected.size === ids.length ? '取消全选' : '全选'}</button>`}
    </div>
    <div class="fav-edit-head">
      <h2 class="page-title" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis">${escapeHtml(cat.name)}</h2>
      <p class="fav-caption">${order ? '使用上移、下移按钮，保存后应用新顺序。' : '只从当前分组移除，其他分组中的收藏会保留。'}</p>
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
  showActionDialog('管理分组', '点击分组名称切换分组。',
    '<button class="btn-primary-pill" onclick="openCreateFavCategoryDialog()">新建分组</button>',
    `<div class="group-list">${entries}</div>`);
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
  startFavoriteEdit,
  finishFavoriteEdit,
  moveFavorite,
  selectFavorites,
  confirmFavoriteRemoval,
  commitFavoriteEdit,
  renderFavoriteEditor,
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
  startFavoriteEdit,
  finishFavoriteEdit,
  moveFavorite,
  selectFavorites,
  confirmFavoriteRemoval,
  commitFavoriteEdit,
  renderFavoriteEditor,
  openGroupMenu,
};
