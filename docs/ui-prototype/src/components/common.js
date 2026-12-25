import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { state } from '../state/store.js';
import { escapeHtml } from '../core/utils.js';
import {
  syncFavoriteIdsFromCategories,
  getTrackCategoryIds,
  resolveUniqueCategoryName,
  defaultArtistCategoryBase,
  createFavoriteCategory,
} from '../state/favorite-utils.js';

import { showProtoToast } from './Toast.js';
import {
  coverHtml,
  maybeLong,
  filterTracksByQuery,
  trackRowHtml,
  renderSkeletonRows,
} from './TrackRow.js';
import { playAllButtonHtml } from './PlayAllButton.js';
import { inlineSearchBarHtml } from './InlineSearchBar.js';
import {
  closeDialog,
  togglePlatform,
  openTagSheet,
  closeTagSheet,
  selectPlaylistTag,
  platformPopupHtml,
  openPlatformSheet,
  closePlatformSheet,
  selectDiscoverPlatform,
} from './Dialog.js';
import {
  openTrackMoreSheet,
  openAnchoredMenu,
  closeTrackMoreSheet,
} from './AnchoredMenu.js';

function toggleFavoriteSongList(playlistId) {
  const idx = state.favoriteSongListIds.indexOf(playlistId);
  const isFavNow = idx < 0;
  if (idx >= 0) {
    state.favoriteSongListIds.splice(idx, 1);
    showProtoToast('已取消收藏歌单');
  } else {
    state.favoriteSongListIds.push(playlistId);
    showProtoToast('已收藏歌单');
  }
  const favBtn = document.getElementById('detail-fav-btn');
  if (favBtn && state.selectedDetailPlaylist?.id === playlistId) {
    favBtn.classList.toggle('fav-active', isFavNow);
    const label = isFavNow ? '取消收藏歌单' : '收藏歌单';
    favBtn.setAttribute('aria-label', label);
    favBtn.setAttribute('title', label);
    favBtn.innerHTML = ICONS.heartAction(isFavNow);
  } else {
    renderDetail();
  }
  renderFavoritesOverlay();
  renderMine();
}

registerGlobals({
  toggleFavoriteSongList,
});

export {
  escapeHtml,
  syncFavoriteIdsFromCategories,
  getTrackCategoryIds,
  resolveUniqueCategoryName,
  defaultArtistCategoryBase,
  createFavoriteCategory,
  toggleFavoriteSongList,
  coverHtml,
  maybeLong,
  filterTracksByQuery,
  trackRowHtml,
  renderSkeletonRows,
  playAllButtonHtml,
  inlineSearchBarHtml,
  showProtoToast,
  openTrackMoreSheet,
  openAnchoredMenu,
  closeTrackMoreSheet,
  closeDialog,
  togglePlatform,
  openTagSheet,
  closeTagSheet,
  selectPlaylistTag,
  platformPopupHtml,
  openPlatformSheet,
  closePlatformSheet,
  selectDiscoverPlatform,
};
