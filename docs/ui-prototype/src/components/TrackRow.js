import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { COVER_GRADIENTS, playlistArt, trackPlaceholder } from '../state/mock/tracks.js';
import { state } from '../state/store.js';
import { escapeHtml } from '../core/utils.js';

/**
 * 封面占位图渲染（对应 Compose XMusicCoverImage）
 */
function coverHtml(gradIdx, cls, extra = '', track = null) {
  const art = track ? track.demoCover || trackPlaceholder(track)
    : ['playlist-cover', 'search-playlist-cover', 'detail-hero-cover'].includes(cls)
    ? playlistArt[gradIdx] : COVER_GRADIENTS[gradIdx % COVER_GRADIENTS.length];
  return `
    <div class="cover ${cls}" style="background:${escapeHtml(art)};">
      ${track?.demoCover ? '' : `
      <svg viewBox="0 0 24 24" fill="rgba(255,255,255,0.88)"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>
      `}
      ${extra}
    </div>
  `;
}

/**
 * 超长截断演示态文本拼接辅助
 */
function maybeLong(text, suffix = '（超长标题自适应单行/双行省略号截断效果验证文本示例）') {
  return state.viewState === 'long' ? text + suffix : text;
}

/**
 * 本地曲目按歌名、歌手、专辑不区分大小写过滤（对应 Compose filterTracksLocally）
 */
function filterTracksByQuery(tracks, query) {
  const q = (query || '').trim().toLowerCase();
  if (!q) return tracks;
  return tracks.filter(t =>
    (t.name || '').toLowerCase().includes(q) ||
    (t.artist || '').toLowerCase().includes(q) ||
    (t.album || '').toLowerCase().includes(q)
  );
}

/**
 * 封面左下角单字平台角标（对应 Compose XMusicTrackRow showPlatformBadge）
 */
function platformCornerBadgeHtml(platform) {
  const ch = typeof getPlatformCompactChar === 'function' ? getPlatformCompactChar(platform) : '';
  if (!ch) return '';
  return `<span class="cover-platform-badge" aria-hidden="true">${escapeHtml(ch)}</span>`;
}

/**
 * 标准歌曲列表行渲染（对应 Compose XMusicTrackRow）
 */
function trackRowHtml(track, index, showCover = false, highlightTop3 = false, extraTag = '', options = {}) {
  const isPlaying = track.id === state.currentTrackId;
  const isMissing = Boolean(
    track.isLocal && track.missingDemo && state.localMusic?.includeMissingDemo
  );
  const badgeCls = track.quality === 'HQ' ? 'quality-badge neutral' : 'quality-badge';
  const showPlatformCorner = Boolean(options?.showPlatformCorner);
  const favContext = options?.favContext || null;
  const cornerBadge = showCover && showPlatformCorner && track.platform
    ? platformCornerBadgeHtml(track.platform)
    : '';
  const moreArgs = favContext
    ? `'${track.id}', this, '${favContext}'`
    : `'${track.id}', this`;
  return `
    <div class="track-row ${isPlaying ? 'playing' : ''} ${isMissing ? 'track-missing' : ''}" onclick="playTrack('${track.id}')">
      ${showCover
        ? coverHtml(track.grad, 'track-cover', cornerBadge, track)
        : `<div class="track-index ${highlightTop3 && index < 3 ? 'top3' : ''}">${isPlaying && !highlightTop3 ? '<span class="queue-wave" role="img" aria-label="当前曲目"><i></i><i></i><i></i></span>' : index + 1}</div>`
      }
      <div class="track-meta">
        <div class="track-title">${maybeLong(track.name)}</div>
        <div class="track-sub-row">
          ${isMissing ? '<span class="missing-badge">文件已失效</span>' : `<span class="${badgeCls}">${track.quality}</span>`}
          <span class="track-sub">${maybeLong(track.artist + ' · ' + track.album, ' - 专辑名称截断测试')}${extraTag ? `<span class="fav-group-tag">${escapeHtml(extraTag)}</span>` : ''}</span>
        </div>
      </div>
      ${highlightTop3 && isPlaying ? '<span class="queue-wave" role="img" aria-label="当前曲目"><i></i><i></i><i></i><i></i></span>' : ''}
      <button class="icon-btn" onclick="event.stopPropagation(); openTrackMoreSheet(${moreArgs})" aria-label="更多操作" title="更多操作">
        ${ICONS.moreVert}
      </button>
    </div>
  `;
}

/**
 * 歌曲列表骨架屏占位行
 */
function renderSkeletonRows(count = 6) {
  return Array.from({ length: count }).map(() => `
    <div style="display:flex;align-items:center;gap:12px;padding:10px 0;">
      <div class="skeleton" style="width:44px;height:44px;border-radius:10px;flex-shrink:0;"></div>
      <div style="flex:1;">
        <div class="skeleton" style="height:14px;width:62%;margin-bottom:8px;"></div>
        <div class="skeleton" style="height:11px;width:40%;"></div>
      </div>
    </div>
  `).join('');
}

registerGlobals({
  coverHtml,
  maybeLong,
  filterTracksByQuery,
  platformCornerBadgeHtml,
  trackRowHtml,
  renderSkeletonRows,
});

export {
  coverHtml,
  maybeLong,
  filterTracksByQuery,
  platformCornerBadgeHtml,
  trackRowHtml,
  renderSkeletonRows,
};
