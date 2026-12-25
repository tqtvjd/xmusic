import { registerGlobals } from '../core/registry.js';
import { state } from './store.js';

function syncFavoriteIdsFromCategories() {
  const set = new Set();
  state.favoriteCategories.forEach(cat => cat.trackIds.forEach(id => set.add(id)));
  state.favoriteIds = Array.from(set);
}

function getTrackCategoryIds(trackId) {
  return state.favoriteCategories.filter(c => c.trackIds.includes(trackId)).map(c => c.id);
}

function resolveUniqueCategoryName(baseName) {
  const base = (baseName || '').trim() || '新建分组';
  const existing = new Set(state.favoriteCategories.map(c => c.name.trim().toLowerCase()));
  if (!existing.has(base.toLowerCase())) return base;
  let suffix = 2;
  while (existing.has(`${base}（${suffix}）`.toLowerCase())) {
    suffix++;
  }
  return `${base}（${suffix}）`;
}

function defaultArtistCategoryBase(track) {
  const artist = (track?.artist || '').trim();
  return artist ? `${artist}的歌` : '新建分组';
}

function createFavoriteCategory(rawName) {
  const name = (rawName || '').trim();
  if (!name) return null;
  const uniqueName = resolveUniqueCategoryName(name);
  const created = { id: 'cat_' + Date.now() + '_' + state.favoriteCategories.length, name: uniqueName, isDefault: false, trackIds: [] };
  state.favoriteCategories.push(created);
  return created;
}

registerGlobals({
  syncFavoriteIdsFromCategories,
  getTrackCategoryIds,
  resolveUniqueCategoryName,
  defaultArtistCategoryBase,
  createFavoriteCategory,
});

export {
  syncFavoriteIdsFromCategories,
  getTrackCategoryIds,
  resolveUniqueCategoryName,
  defaultArtistCategoryBase,
  createFavoriteCategory,
};
