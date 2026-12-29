import './artist-detail.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import {
  COVER_GRADIENTS,
  ALBUM_DETAILS,
  getArtistDetailData,
  getPlatformDisplayName,
} from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';
import { escapeHtml } from '../../core/utils.js';

let artistBioExpanded = false;

function parseTrackArtists(artistStr) {
  const parts = String(artistStr || '')
    .split(/[/、,&]/)
    .map(s => s.trim())
    .filter(Boolean);
  return [...new Set(parts)];
}

function openArtistFromTrack(trackId) {
  const track = findTrackById(trackId);
  if (!track) return;
  const artists = parseTrackArtists(track.artist);
  if (artists.length === 0) return;
  if (artists.length === 1) {
    const id = track.artistIds?.[0] || artists[0];
    openArtistDetail(id, track.platform, { pushHistory: false });
    return;
  }
  openArtistPickerSheet(artists, track);
}

function openArtistPickerSheet(artists, track) {
  const scrim = document.getElementById('artist-picker-scrim');
  const sheet = document.getElementById('artist-picker-sheet');
  if (!scrim || !sheet) return;
  sheet.innerHTML = `
    <div class="sheet-handle"></div>
    <div class="artist-picker-head">
      <h3 id="artist-picker-title">选择要查看的歌手</h3>
      <button type="button" class="icon-btn" onclick="closeArtistPickerSheet()" aria-label="关闭">${ICONS.closeRounded}</button>
    </div>
    <div class="artist-picker-list">
      ${artists.map((name, idx) => {
        const artistId = track?.artistIds?.[idx] || name;
        const grad = COVER_GRADIENTS[(name.length + idx) % COVER_GRADIENTS.length];
        return `
          <button
            type="button"
            class="artist-picker-item"
            data-artist-id="${escapeHtml(artistId)}"
            data-platform="${escapeHtml(track?.platform || '')}"
            onclick="closeArtistPickerSheet();openArtistDetail(this.dataset.artistId,this.dataset.platform,{pushHistory:false})">
            <span class="artist-picker-avatar" style="background:${escapeHtml(grad)};">${escapeHtml(name.slice(0, 1))}</span>
            <span class="artist-picker-name">${escapeHtml(name)}</span>
            ${ICONS.chevronRight}
          </button>
        `;
      }).join('')}
    </div>
  `;
  scrim.classList.add('active');
}

function closeArtistPickerSheet() {
  document.getElementById('artist-picker-scrim')?.classList.remove('active');
}

function openArtistDetail(artistIdOrName, platform = '', options = {}) {
  const pushHistory = Boolean(options?.pushHistory);
  if (pushHistory) {
    if (state.selectedAlbumDetail) {
      state.detailBackStack.push({ type: 'album', data: state.selectedAlbumDetail });
    } else if (state.selectedArtistDetail) {
      state.detailBackStack.push({ type: 'artist', data: state.selectedArtistDetail });
    }
  } else {
    state.detailBackStack = [];
  }
  state.selectedAlbumDetail = null;
  state.selectedArtistDetail = getArtistDetailData(artistIdOrName, platform || '聚合搜索');
  state.artistDetailTab = 'songs';
  state.artistDetailSearchOpen = false;
  state.artistDetailSearchQuery = '';
  artistBioExpanded = false;
  renderAll();
}

function closeArtistOrAlbumDetail() {
  const prev = state.detailBackStack.pop();
  if (prev?.type === 'artist') {
    state.selectedAlbumDetail = null;
    state.selectedArtistDetail = prev.data;
    state.artistDetailSearchOpen = false;
    state.artistDetailSearchQuery = '';
    renderAll();
    return;
  }
  if (prev?.type === 'album') {
    state.selectedArtistDetail = null;
    state.selectedAlbumDetail = prev.data;
    state.albumDetailSearchOpen = false;
    state.albumDetailSearchQuery = '';
    renderAll();
    return;
  }
  state.selectedArtistDetail = null;
  state.selectedAlbumDetail = null;
  state.artistDetailSearchOpen = false;
  state.artistDetailSearchQuery = '';
  state.albumDetailSearchOpen = false;
  state.albumDetailSearchQuery = '';
  renderAll();
}

function switchArtistDetailTab(tab) {
  state.artistDetailTab = tab;
  if (tab !== 'songs') {
    state.artistDetailSearchOpen = false;
    state.artistDetailSearchQuery = '';
  }
  renderArtistDetail();
}

function toggleArtistBio() {
  artistBioExpanded = !artistBioExpanded;
  const wrap = document.querySelector('#overlay-artist-detail .artist-bio-wrap');
  if (wrap) wrap.classList.toggle('expanded', artistBioExpanded);
}

function setArtistSearchOpen(next) {
  state.artistDetailSearchOpen = next;
  if (!next) {
    state.artistDetailSearchQuery = '';
  }
  renderArtistDetail();
  if (next) {
    document.getElementById('artist-filter-input')?.focus();
  }
}

function onArtistSearchInput(value) {
  state.artistDetailSearchQuery = value;
  const bar = document.getElementById('artist-top-bar');
  if (bar) bar.classList.toggle('has-filter', Boolean(value.trim()));
  updateArtistSongsBody();
}

function getArtistTracks(artist) {
  return (artist.hotTrackIds || []).map(id => findTrackById(id)).filter(Boolean);
}

function getArtistAlbums(artist) {
  if (Array.isArray(artist.fallbackAlbums) && artist.fallbackAlbums.length > 0) {
    return artist.fallbackAlbums;
  }
  return (artist.albumIds || []).map(id => ALBUM_DETAILS[id]).filter(Boolean);
}

function playArtistAll() {
  const artist = state.selectedArtistDetail;
  if (!artist) return;
  const tracks = filterTracksByQuery(getArtistTracks(artist), state.artistDetailSearchQuery);
  if (tracks.length > 0) playCollection(tracks.map(t => t.id));
}

function onArtistDetailScroll(scrollTop) {
  const overlay = document.getElementById('overlay-artist-detail');
  if (!overlay) return;
  const progress = Math.max(0, Math.min(1, (scrollTop - 30) / 150));
  overlay.style.setProperty('--artist-scroll-progress', progress.toFixed(3));
  const bar = document.getElementById('artist-top-bar');
  if (bar) bar.classList.toggle('scrolled', progress >= 0.55);
  const heroContent = overlay.querySelector('.artist-hero-content');
  if (heroContent) heroContent.style.opacity = String(Math.max(0.15, 1 - progress * 0.85));
}

function updateArtistSongsBody() {
  const artist = state.selectedArtistDetail;
  if (!artist || state.artistDetailTab !== 'songs') return;
  const tracks = getArtistTracks(artist);
  const filtered = filterTracksByQuery(tracks, state.artistDetailSearchQuery);
  const hasQuery = Boolean(state.artistDetailSearchQuery.trim());
  const countEl = document.getElementById('artist-track-count');
  const playBtn = document.getElementById('artist-play-all-btn');
  const listEl = document.getElementById('artist-track-list');
  if (countEl) countEl.textContent = hasQuery ? `匹配 ${filtered.length} / ${tracks.length} 首` : `共 ${tracks.length} 首`;
  if (playBtn) {
    playBtn.disabled = filtered.length === 0;
    playBtn.innerHTML = `${ICONS.playRounded(13)} ${hasQuery ? '播放匹配' : '播放全部'}`;
  }
  if (listEl) {
    listEl.innerHTML = filtered.length > 0
      ? filtered.map((t, i) => trackRowHtml(t, i, true, false, '', { showPlatformCorner: true })).join('')
      : `<div class="empty-state" style="padding:36px 16px;">未找到与“${escapeHtml(state.artistDetailSearchQuery)}”匹配的歌曲</div>`;
  }
}

function renderArtistDetail() {
  const overlay = document.getElementById('overlay-artist-detail');
  if (!overlay) return;
  const artist = state.selectedArtistDetail;
  overlay.classList.toggle('active', Boolean(artist));
  if (!artist) {
    overlay.innerHTML = '';
    return;
  }
  const grad = COVER_GRADIENTS[(artist.avatarGrad || 0) % COVER_GRADIENTS.length];
  const tracks = getArtistTracks(artist);
  const filtered = filterTracksByQuery(tracks, state.artistDetailSearchQuery);
  const albums = getArtistAlbums(artist);
  const isSongsTab = state.artistDetailTab === 'songs';
  const hasQuery = Boolean(state.artistDetailSearchQuery.trim());
  const topBarClasses = [
    'detail-top-bar',
    state.artistDetailSearchOpen ? 'search-open' : '',
    hasQuery ? 'has-filter' : ''
  ].filter(Boolean).join(' ');

  overlay.style.setProperty('--artist-scroll-progress', '0');
  overlay.innerHTML = `
    <div id="artist-top-bar" class="${topBarClasses}">
      <div style="display:flex;align-items:center;gap:4px;height:48px;">
        <button type="button" class="icon-btn" onclick="closeArtistOrAlbumDetail()" aria-label="返回">${ICONS.backRounded}</button>
        <div class="detail-search-slot">
          <div class="detail-nav-title">${escapeHtml(artist.name)}</div>
          ${isSongsTab ? `
          <div class="detail-search-pill">
            <input id="artist-filter-input" class="detail-search-input" type="search" placeholder="筛选歌手热门歌曲..." value="${escapeHtml(state.artistDetailSearchQuery)}" oninput="onArtistSearchInput(this.value)" />
            <button type="button" class="icon-btn detail-search-btn" onclick="setArtistSearchOpen(true)" aria-label="搜索歌曲">
              ${ICONS.searchRounded(18)}
              <span class="detail-search-dot"></span>
            </button>
            <button type="button" class="icon-btn detail-search-clear" onclick="setArtistSearchOpen(false)" aria-label="关闭搜索">${ICONS.closeRounded}</button>
          </div>
          ` : ''}
        </div>
      </div>
    </div>

    <div class="artist-hero-backdrop">
      <div class="artist-hero-bg" style="background:${escapeHtml(grad)};"></div>
      <div class="artist-hero-scrim"></div>
    </div>

    <div class="overlay-scroll detail-scroll" onscroll="onArtistDetailScroll(this.scrollTop)">
      <div class="artist-hero-content">
        <div class="artist-hero-row">
          <div class="artist-avatar" style="background:${escapeHtml(grad)};">${escapeHtml(artist.name.slice(0, 1))}</div>
          <div class="artist-hero-info">
            <div class="artist-hero-name">${escapeHtml(artist.name)}</div>
            ${artist.alias ? `<div class="artist-hero-alias">${escapeHtml(artist.alias)}</div>` : ''}
            <div class="artist-hero-pills">
              <span class="artist-pill">${escapeHtml(getPlatformDisplayName(artist.platform))}</span>
              <span class="artist-pill">单曲 ${artist.songCount}</span>
              <span class="artist-pill">专辑 ${artist.albumCount}</span>
            </div>
          </div>
        </div>
        ${artist.bio ? `
        <div class="artist-bio-wrap ${artistBioExpanded ? 'expanded' : ''}" onclick="toggleArtistBio()">
          <div class="artist-bio-text">${escapeHtml(artist.bio)}</div>
          <span class="artist-bio-chevron">${ICONS.chevronDown}</span>
        </div>
        ` : ''}
      </div>

      <div class="artist-sheet">
        ${artist.fallbackMode ? `
        <div class="artist-fallback-banner">
          <span>当前平台未提供原生歌手详情，已按歌手名称聚合检索结果</span>
        </div>
        ` : ''}
        <div class="artist-tabs" role="tablist">
          <button type="button" role="tab" aria-selected="${isSongsTab}" class="artist-tab-btn ${isSongsTab ? 'active' : ''}" onclick="switchArtistDetailTab('songs')">热门歌曲 (${tracks.length})</button>
          <button type="button" role="tab" aria-selected="${!isSongsTab}" class="artist-tab-btn ${!isSongsTab ? 'active' : ''}" onclick="switchArtistDetailTab('albums')">专辑 (${albums.length})</button>
        </div>

        ${isSongsTab ? `
        <div class="artist-sticky-bar">
          <button id="artist-play-all-btn" type="button" class="play-all-pill" ${filtered.length === 0 ? 'disabled' : ''} onclick="playArtistAll()">${ICONS.playRounded(13)} ${hasQuery ? '播放匹配' : '播放全部'}</button>
          <span id="artist-track-count" class="artist-sticky-count">${hasQuery ? `匹配 ${filtered.length} / ${tracks.length} 首` : `共 ${tracks.length} 首`}</span>
        </div>
        <div id="artist-track-list">
          ${filtered.length > 0
            ? filtered.map((t, i) => trackRowHtml(t, i, true, false, '', { showPlatformCorner: true })).join('')
            : `<div class="empty-state" style="padding:36px 16px;">暂无相关歌曲</div>`
          }
        </div>
        ` : `
        <div class="artist-album-grid">
          ${albums.length > 0 ? albums.map(al => {
            const alGrad = COVER_GRADIENTS[(al.coverGrad || 0) % COVER_GRADIENTS.length];
            const alCount = al.trackCount || (al.trackIds ? al.trackIds.length : 0);
            return `
              <button
                type="button"
                class="artist-album-card"
                data-album-id="${escapeHtml(al.id)}"
                data-artist="${escapeHtml(artist.name)}"
                data-platform="${escapeHtml(al.platform || artist.platform)}"
                onclick="openAlbumDetail(this.dataset.albumId,this.dataset.artist,this.dataset.platform,{pushHistory:true})">
                <div class="cover artist-album-cover" style="background:${escapeHtml(alGrad)};">
                  <svg viewBox="0 0 24 24" fill="rgba(255,255,255,0.88)"><path d="M12 3v10.55c-.59-.34-1.27-.55-2-.55-2.21 0-4 1.79-4 4s1.79 4 4 4 4-1.79 4-4V7h4V3h-6z"/></svg>
                </div>
                <div class="artist-album-name">${escapeHtml(al.name)}</div>
                <div class="artist-album-meta">${[al.releaseDate, alCount ? `${alCount} 首` : ''].filter(Boolean).join(' · ')}</div>
              </button>
            `;
          }).join('') : `<div class="empty-state" style="grid-column:1/-1;padding:36px 16px;">暂无专辑数据</div>`}
        </div>
        `}
      </div>
    </div>
  `;
}

registerGlobals({
  parseTrackArtists,
  openArtistFromTrack,
  openArtistPickerSheet,
  closeArtistPickerSheet,
  openArtistDetail,
  closeArtistOrAlbumDetail,
  switchArtistDetailTab,
  toggleArtistBio,
  setArtistSearchOpen,
  onArtistSearchInput,
  playArtistAll,
  onArtistDetailScroll,
  renderArtistDetail,
});

export {
  parseTrackArtists,
  openArtistFromTrack,
  openArtistPickerSheet,
  closeArtistPickerSheet,
  openArtistDetail,
  closeArtistOrAlbumDetail,
  renderArtistDetail,
};
