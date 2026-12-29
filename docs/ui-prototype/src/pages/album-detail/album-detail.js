import './album-detail.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import {
  COVER_GRADIENTS,
  getAlbumDetailData,
  getPlatformDisplayName,
} from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';
import { escapeHtml } from '../../core/utils.js';

let albumBioExpanded = false;

function openAlbumFromTrack(trackId) {
  const track = findTrackById(trackId);
  if (!track || !track.album) return;
  openAlbumDetail(track.albumId || track.album, track.artist, track.platform, { pushHistory: false });
}

function openAlbumDetail(albumIdOrName, fallbackArtist = '', platform = '', options = {}) {
  const pushHistory = Boolean(options?.pushHistory);
  if (pushHistory) {
    if (state.selectedArtistDetail) {
      state.detailBackStack.push({ type: 'artist', data: state.selectedArtistDetail });
    } else if (state.selectedAlbumDetail) {
      state.detailBackStack.push({ type: 'album', data: state.selectedAlbumDetail });
    }
  } else {
    state.detailBackStack = [];
  }
  state.selectedArtistDetail = null;
  state.selectedAlbumDetail = getAlbumDetailData(albumIdOrName, fallbackArtist, platform || '聚合搜索');
  state.albumDetailSearchOpen = false;
  state.albumDetailSearchQuery = '';
  albumBioExpanded = false;
  renderAll();
}

function toggleAlbumBio() {
  albumBioExpanded = !albumBioExpanded;
  const wrap = document.querySelector('#overlay-album-detail .album-bio-wrap');
  if (wrap) wrap.classList.toggle('expanded', albumBioExpanded);
}

function setAlbumSearchOpen(next) {
  state.albumDetailSearchOpen = next;
  if (!next) {
    state.albumDetailSearchQuery = '';
  }
  renderAlbumDetail();
  if (next) {
    document.getElementById('album-filter-input')?.focus();
  }
}

function onAlbumSearchInput(value) {
  state.albumDetailSearchQuery = value;
  const bar = document.getElementById('album-top-bar');
  if (bar) bar.classList.toggle('has-filter', Boolean(value.trim()));
  updateAlbumTracksBody();
}

function getAlbumTracks(album) {
  return (album.trackIds || []).map(id => findTrackById(id)).filter(Boolean);
}

function albumTrackSummary(tracks, filtered) {
  if (state.albumDetailSearchQuery.trim()) return `匹配 ${filtered.length} / ${tracks.length} 首`;
  const count = `共 ${tracks.length} 首`;
  if (tracks.length === 0 || !tracks.every(t => /^\d+:[0-5]\d$/.test(t.duration))) return count;
  const seconds = tracks.reduce((sum, track) => {
    const [m, s] = track.duration.split(':').map(Number);
    return sum + m * 60 + s;
  }, 0);
  return `${count} · 约 ${Math.max(1, Math.round(seconds / 60))} 分钟`;
}

function playAlbumAll() {
  const album = state.selectedAlbumDetail;
  if (!album) return;
  const tracks = filterTracksByQuery(getAlbumTracks(album), state.albumDetailSearchQuery);
  if (tracks.length > 0) playCollection(tracks.map(t => t.id));
}

function onAlbumDetailScroll(scrollTop) {
  const overlay = document.getElementById('overlay-album-detail');
  if (!overlay) return;
  const progress = Math.max(0, Math.min(1, (scrollTop - 30) / 150));
  overlay.style.setProperty('--album-scroll-progress', progress.toFixed(3));
  const bar = document.getElementById('album-top-bar');
  if (bar) bar.classList.toggle('scrolled', progress >= 0.55);
  const heroContent = overlay.querySelector('.album-hero-content');
  if (heroContent) heroContent.style.opacity = String(Math.max(0.15, 1 - progress * 0.85));
}

function updateAlbumTracksBody() {
  const album = state.selectedAlbumDetail;
  if (!album) return;
  const tracks = getAlbumTracks(album);
  const filtered = filterTracksByQuery(tracks, state.albumDetailSearchQuery);
  const hasQuery = Boolean(state.albumDetailSearchQuery.trim());
  const countEl = document.getElementById('album-track-count');
  const playBtn = document.getElementById('album-play-all-btn');
  const listEl = document.getElementById('album-track-list');
  if (countEl) countEl.textContent = albumTrackSummary(tracks, filtered);
  if (playBtn) {
    playBtn.disabled = filtered.length === 0;
    playBtn.innerHTML = `${ICONS.playRounded(13)} ${hasQuery ? '播放匹配' : '播放全部'}`;
  }
  if (listEl) {
    listEl.innerHTML = filtered.length > 0
      ? filtered.map((t, i) => trackRowHtml(t, i, false, false)).join('')
      : `<div class="empty-state" style="padding:36px 16px;">未找到与“${escapeHtml(state.albumDetailSearchQuery)}”匹配的曲目</div>`;
  }
}

function openArtistFromAlbum() {
  const album = state.selectedAlbumDetail;
  if (!album) return;
  const target = album.artistIds?.[0] || album.artist;
  if (target) {
    openArtistDetail(target, album.platform, { pushHistory: true });
  }
}

function renderAlbumDetail() {
  const overlay = document.getElementById('overlay-album-detail');
  if (!overlay) return;
  const album = state.selectedAlbumDetail;
  overlay.classList.toggle('active', Boolean(album));
  if (!album) {
    overlay.innerHTML = '';
    return;
  }
  const grad = COVER_GRADIENTS[(album.coverGrad || 0) % COVER_GRADIENTS.length];
  const tracks = getAlbumTracks(album);
  const filtered = filterTracksByQuery(tracks, state.albumDetailSearchQuery);
  const hasQuery = Boolean(state.albumDetailSearchQuery.trim());
  const topBarClasses = [
    'detail-top-bar',
    state.albumDetailSearchOpen ? 'search-open' : '',
    hasQuery ? 'has-filter' : ''
  ].filter(Boolean).join(' ');

  overlay.style.setProperty('--album-scroll-progress', '0');
  overlay.innerHTML = `
    <div id="album-top-bar" class="${topBarClasses}">
      <div style="display:flex;align-items:center;gap:4px;height:48px;">
        <button type="button" class="icon-btn" onclick="closeArtistOrAlbumDetail()" aria-label="返回">${ICONS.backRounded}</button>
        <div class="detail-search-slot">
          <div class="detail-nav-title">${escapeHtml(album.name)}</div>
          <div class="detail-search-pill">
            <input id="album-filter-input" class="detail-search-input" type="search" placeholder="筛选专辑内曲目..." value="${escapeHtml(state.albumDetailSearchQuery)}" oninput="onAlbumSearchInput(this.value)" />
            <button type="button" class="icon-btn detail-search-btn" onclick="setAlbumSearchOpen(true)" aria-label="搜索曲目">
              ${ICONS.searchRounded(18)}
              <span class="detail-search-dot"></span>
            </button>
            <button type="button" class="icon-btn detail-search-clear" onclick="setAlbumSearchOpen(false)" aria-label="关闭搜索">${ICONS.closeRounded}</button>
          </div>
        </div>
      </div>
    </div>

    <div class="album-hero-backdrop">
      <div class="album-hero-bg" style="background:${escapeHtml(grad)};"></div>
      <div class="album-hero-scrim"></div>
    </div>

    <div class="overlay-scroll detail-scroll" onscroll="onAlbumDetailScroll(this.scrollTop)">
      <div class="album-hero-content">
        <div class="album-hero-row">
          <div class="cover album-hero-cover" style="background:${escapeHtml(grad)};">
            <svg viewBox="0 0 24 24" fill="rgba(255,255,255,0.88)"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>
          </div>
          <div class="album-hero-info">
            <div class="album-hero-title">${escapeHtml(album.name)}</div>
            <button type="button" class="album-artist-link" onclick="openArtistFromAlbum()">
              <span>${escapeHtml(album.artist || '未知歌手')}</span>
              <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M9.5 6.5l5.5 5.5-5.5 5.5"/></svg>
            </button>
            <div class="album-hero-meta">
              <span class="album-pill">${escapeHtml(getPlatformDisplayName(album.platform))}</span>
              ${album.releaseDate ? `<span class="album-pill">${escapeHtml(album.releaseDate)}</span>` : ''}
              ${album.company ? `<span class="album-pill">${escapeHtml(album.company)}</span>` : ''}
            </div>
          </div>
        </div>
        ${album.bio ? `
        <div class="album-bio-wrap ${albumBioExpanded ? 'expanded' : ''}" onclick="toggleAlbumBio()">
          <div class="album-bio-text">${escapeHtml(album.bio)}</div>
          <span class="album-bio-chevron">${ICONS.chevronDown}</span>
        </div>
        ` : ''}
      </div>

      <div class="album-sheet">
        ${album.fallbackMode ? `
        <div class="album-fallback-banner">
          <span>当前平台未提供原生专辑详情，已按专辑名称聚合检索结果</span>
        </div>
        ` : ''}
        <div class="album-sticky-bar">
          <button id="album-play-all-btn" type="button" class="play-all-pill" ${filtered.length === 0 ? 'disabled' : ''} onclick="playAlbumAll()">${ICONS.playRounded(13)} ${hasQuery ? '播放匹配' : '播放全部'}</button>
          <span id="album-track-count" class="album-sticky-count">${albumTrackSummary(tracks, filtered)}</span>
        </div>
        <div id="album-track-list">
          ${filtered.length > 0
            ? filtered.map((t, i) => trackRowHtml(t, i, false, false)).join('')
            : `<div class="empty-state" style="padding:36px 16px;">暂无专辑曲目</div>`
          }
        </div>
      </div>
    </div>
  `;
}

registerGlobals({
  openAlbumFromTrack,
  openAlbumDetail,
  toggleAlbumBio,
  setAlbumSearchOpen,
  onAlbumSearchInput,
  playAlbumAll,
  onAlbumDetailScroll,
  openArtistFromAlbum,
  renderAlbumDetail,
});

export {
  openAlbumFromTrack,
  openAlbumDetail,
  renderAlbumDetail,
};
