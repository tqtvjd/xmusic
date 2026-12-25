import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

let favPickerTrackId = null;
let favPickerInitialIds = new Set();
let favPickerSelectedIds = new Set();
let favPickerNewName = '';

function setFavPickerNewName(val) {
  favPickerNewName = val;
}

function openFavoriteCategoryPicker(trackId) {
  const t = findTrackById(trackId);
  if (!t) return;
  favPickerTrackId = trackId;
  const existing = getTrackCategoryIds(trackId);
  favPickerInitialIds = new Set(existing);
  if (existing.length > 0) {
    favPickerSelectedIds = new Set(existing);
  } else {
    const defaultCat = state.favoriteCategories.find(c => c.isDefault) || state.favoriteCategories[0];
    favPickerSelectedIds = new Set(defaultCat ? [defaultCat.id] : []);
  }
  favPickerNewName = '';
  renderFavoriteCategoryPicker();
  document.getElementById('fav-picker-scrim')?.classList.add('active');
}

function closeFavoriteCategoryPicker() {
  document.getElementById('fav-picker-scrim')?.classList.remove('active');
  favPickerTrackId = null;
}

function toggleFavPickerCategory(catId) {
  if (favPickerSelectedIds.has(catId)) {
    favPickerSelectedIds.delete(catId);
  } else {
    favPickerSelectedIds.add(catId);
  }
  renderFavoriteCategoryPicker();
}

function createCategoryInPicker() {
  const t = findTrackById(favPickerTrackId);
  const targetName = favPickerNewName.trim() || defaultArtistCategoryBase(t);
  const created = createFavoriteCategory(targetName);
  if (!created) return;
  favPickerSelectedIds.add(created.id);
  favPickerNewName = '';
  renderFavoriteCategoryPicker();
  showProtoToast(`已新建并勾选「${created.name}」`);
}

function applyFavoriteCategoryPicker() {
  if (!favPickerTrackId) return;
  const trackId = favPickerTrackId;
  const selected = new Set(favPickerSelectedIds);
  let addedCount = 0;
  let removedCount = 0;
  state.favoriteCategories.forEach(cat => {
    const has = cat.trackIds.includes(trackId);
    const shouldHave = selected.has(cat.id);
    if (shouldHave && !has) {
      cat.trackIds.push(trackId);
      addedCount++;
    }
    if (!shouldHave && has) {
      cat.trackIds = cat.trackIds.filter(id => id !== trackId);
      removedCount++;
    }
  });
  syncFavoriteIdsFromCategories();
  closeFavoriteCategoryPicker();
  renderAll();
  if (selected.size === 0) {
    showProtoToast(removedCount > 0 ? '已从所有分组移除收藏' : '未收藏该歌曲');
  } else if (selected.size === 1) {
    const onlyCat = state.favoriteCategories.find(c => selected.has(c.id));
    if (removedCount > 0 && addedCount === 0) {
      showProtoToast(`已更新，仅保留在「${onlyCat?.name || '收藏'}」`);
    } else {
      showProtoToast(onlyCat ? `已收藏到「${onlyCat.name}」` : '已更新收藏');
    }
  } else {
    showProtoToast(`已更新收藏（共 ${selected.size} 个分组）`);
  }
}

function renderFavoriteCategoryPicker() {
  const sheet = document.getElementById('fav-picker-sheet');
  const t = findTrackById(favPickerTrackId);
  if (!sheet || !t) return;
  const isClearingAll = favPickerInitialIds.size > 0 && favPickerSelectedIds.size === 0;
  const confirmLabel = isClearingAll
    ? '移除收藏'
    : favPickerSelectedIds.size > 0
      ? `确定 (${favPickerSelectedIds.size})`
      : '确定';
  const confirmDisabled = favPickerInitialIds.size === 0 && favPickerSelectedIds.size === 0;
  sheet.innerHTML = `
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
      <h3 style="margin:0;font-size:18px;font-weight:700;">收藏到分组</h3>
      <button class="icon-btn" style="width:32px;height:32px;" onclick="closeFavoriteCategoryPicker()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <div class="fav-picker-track-pill">
      <span class="fav-picker-track-name">${t.name}</span>
      <span style="color:var(--color-on-surface-variant);opacity:0.5;flex-shrink:0;">·</span>
      <span class="fav-picker-track-artist">${t.artist}</span>
    </div>
    <div class="fav-picker-hint">支持多选分组，取消勾选可从对应分组移除</div>
    <div class="fav-picker-list" role="group" aria-label="收藏分组多选列表">
      ${state.favoriteCategories.map(cat => {
        const checked = favPickerSelectedIds.has(cat.id);
        return `
          <div class="fav-picker-row ${checked ? 'checked' : ''}" role="checkbox" aria-checked="${checked}" tabindex="0" onclick="toggleFavPickerCategory('${cat.id}')" onkeydown="if(event.key===' '||event.key==='Enter'){event.preventDefault();toggleFavPickerCategory('${cat.id}');}">
            <span class="fav-picker-checkbox multi">${checked ? ICONS.check : ''}</span>
            <span style="flex:1;font-size:14px;font-weight:600;color:${checked ? 'var(--color-on-primary-container)' : 'var(--color-on-surface)'};white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${escapeHtml(cat.name)}</span>
            <span style="font-size:12px;font-weight:400;color:${checked ? 'var(--color-on-primary-container)' : 'var(--color-on-surface-variant)'};">${cat.trackIds.length}首</span>
          </div>
        `;
      }).join('')}
    </div>
    <div class="fav-picker-create">
      <input type="text" value="${escapeHtml(favPickerNewName)}" placeholder="${escapeHtml(defaultArtistCategoryBase(t))}" oninput="setFavPickerNewName(this.value)" onkeydown="if(event.key==='Enter'){event.preventDefault();createCategoryInPicker();}" />
      <button class="btn-tonal-pill" style="height:40px;padding:0 14px;flex-shrink:0;" onclick="createCategoryInPicker()">+ 新建</button>
    </div>
    <div style="display:flex;justify-content:flex-end;gap:8px;">
      <button class="btn-tonal-pill" style="height:38px;padding:0 18px;" onclick="closeFavoriteCategoryPicker()">取消</button>
      <button class="btn-primary-pill" style="height:38px;padding:0 20px;${isClearingAll ? 'background:var(--color-error);color:#fff;' : ''}" ${confirmDisabled ? 'disabled' : ''} onclick="applyFavoriteCategoryPicker()">${confirmLabel}</button>
    </div>
  `;
}

registerGlobals({
  setFavPickerNewName,
  openFavoriteCategoryPicker,
  closeFavoriteCategoryPicker,
  toggleFavPickerCategory,
  createCategoryInPicker,
  applyFavoriteCategoryPicker,
  renderFavoriteCategoryPicker,
});

export {
  setFavPickerNewName,
  openFavoriteCategoryPicker,
  closeFavoriteCategoryPicker,
  toggleFavPickerCategory,
  createCategoryInPicker,
  applyFavoriteCategoryPicker,
  renderFavoriteCategoryPicker,
};
