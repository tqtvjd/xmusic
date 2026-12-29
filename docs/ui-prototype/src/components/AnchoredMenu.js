import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { getTrackCategoryIds } from '../state/favorite-utils.js';

let trackMoreAnchorEl = null;

/**
 * 打开歌曲行右侧「⋮」锚定更多菜单（对应 Compose XMusicMoreMenu）
 */
function openTrackMoreSheet(id, anchorEl, favContext = null) {
  const t = findTrackById(id);
  if (!t) return;
  const isLocal = Boolean(t.isLocal || t.platform === '本地');
  const catIds = getTrackCategoryIds(t.id);
  const isFav = catIds.length > 0;
  const removeItemHtml = favContext === 'category'
    ? `
      <button class="track-more-item danger" role="menuitem" onclick="closeTrackMoreSheet();removeTrackFromCurrentFavCategory('${t.id}')">
        ${ICONS.trashRounded}
        <span>从当前分组移除</span>
      </button>
    `
    : favContext === 'all'
      ? `
      <button class="track-more-item danger" role="menuitem" onclick="closeTrackMoreSheet();requestRemoveTrackFromAllFavorites('${t.id}')">
        ${ICONS.trashRounded}
        <span>取消收藏</span>
      </button>
    `
      : '';
  openAnchoredMenu(anchorEl, '歌曲操作', `
    <div class="track-more-list">
      <button class="track-more-item" role="menuitem" onclick="playNextInQueue('${t.id}');closeTrackMoreSheet()">
        ${ICONS.playNext}
        <span>下一首播放</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="addToQueue('${t.id}');closeTrackMoreSheet()">
        ${ICONS.queueTail}
        <span>加入播放队列末尾</span>
      </button>
      <button class="track-more-item ${isFav ? 'active-accent' : ''}" role="menuitem" onclick="closeTrackMoreSheet();openFavoriteCategoryPicker('${t.id}')">
        ${ICONS.heartAction(isFav)}
        <span>${isFav ? `收藏到分组 (${catIds.length})` : '添加到收藏'}</span>
      </button>
      ${isLocal ? `
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openLocalTrackInfoDialog('${t.id}')">
        ${ICONS.fileAudio(20)}
        <span>本地文件信息</span>
      </button>
      ` : `
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openSwitchSourceDialog('${t.id}')">
        ${ICONS.switchSourceAction}
        <span>换源播放</span>
      </button>
      `}
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openArtistFromTrack('${t.id}')">
        ${ICONS.artistAction}
        <span>查看歌手</span>
      </button>
      ${t.album ? `
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();openAlbumFromTrack('${t.id}')">
        ${ICONS.albumAction}
        <span>查看专辑</span>
      </button>
      ` : ''}
      ${removeItemHtml}
    </div>
  `);
}

/**
 * 通用锚定弹出菜单，下方空间不足时自动向上翻转
 */
function openAnchoredMenu(anchorEl, label, content) {
  const popup = document.getElementById('track-more-popup');
  const scrim = document.getElementById('track-more-scrim');
  if (!popup || !scrim) return;
  trackMoreAnchorEl = anchorEl || null;
  popup.setAttribute('aria-label', label);
  popup.innerHTML = content;
  const phone = document.getElementById('phone').getBoundingClientRect();
  const rect = anchorEl ? anchorEl.getBoundingClientRect() : {
    left: phone.right - 56,
    right: phone.right - 16,
    top: phone.top + 160,
    bottom: phone.top + 200
  };
  const popupW = popup.offsetWidth || 196;
  const popupH = popup.offsetHeight || 136;
  const center = (rect.left + rect.right) / 2 - phone.left;
  const left = Math.max(14, Math.min(center - popupW + 24, phone.width - popupW - 14));
  const spaceBelow = phone.bottom - rect.bottom - 76;
  const flipUp = spaceBelow < popupH + 10 && (rect.top - phone.top) > popupH + 24;
  const top = flipUp
    ? Math.max(14, rect.top - phone.top - popupH - 6)
    : Math.min(phone.height - popupH - 14, rect.bottom - phone.top + 6);
  popup.classList.toggle('flip-up', flipUp);
  popup.style.left = `${left}px`;
  popup.style.top = `${top}px`;
  const anchorX = Math.max(22, Math.min(center - left, popupW - 22));
  popup.style.setProperty('--anchor-x', `${anchorX}px`);
  scrim.classList.add('active');
  popup.querySelector('button')?.focus();
}

/**
 * 关闭锚定弹出菜单并恢复焦点
 */
function closeTrackMoreSheet() {
  document.getElementById('track-more-scrim')?.classList.remove('active');
  trackMoreAnchorEl?.focus?.();
  trackMoreAnchorEl = null;
}

registerGlobals({
  openTrackMoreSheet,
  openAnchoredMenu,
  closeTrackMoreSheet,
});

export {
  openTrackMoreSheet,
  openAnchoredMenu,
  closeTrackMoreSheet,
};
