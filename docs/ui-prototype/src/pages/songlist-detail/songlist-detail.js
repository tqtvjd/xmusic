import './songlist-detail.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLAYLISTS, SEARCH_DEMO_PLAYLISTS, SEARCH_DEMO_TRACKS, TRACKS, playlistArt } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

let detailTransitionTimer = null;
let detailTransitionSettled = false;
let detailRevealRaf = 0;
function clearDetailTransitionTimer() {
  clearTimeout(detailTransitionTimer);
  detailTransitionTimer = null;
}

function requestPlaylistDetail(retry = false) {
  clearDetailTransitionTimer();
  detailTransitionSettled = Boolean(retry || reduceMotion.matches);
  if (state.selectedDetailPlaylist) {
    requestResult('detail', renderDetail, retry, updateDetailBody);
    if (!detailTransitionSettled) {
      detailTransitionTimer = setTimeout(() => {
        detailTransitionSettled = true;
        if (state.selectedDetailPlaylist) updateDetailBody();
      }, 220);
    }
  }
}

function getDetailTracks() {
  return [...TRACKS, ...SEARCH_DEMO_TRACKS.slice(0, 14)];
}

function detailStickyHeaderHtml(tracks, animate = false) {
  const filtered = filterTracksByQuery(tracks, state.detailSearchQuery);
  const hasQuery = Boolean((state.detailSearchQuery || '').trim());
  const enterCls = animate ? 'detail-actions-enter' : '';
  const countText = hasQuery ? `匹配 ${filtered.length} / ${tracks.length} 首` : `共 ${tracks.length} 首`;
  const playLabel = hasQuery ? `播放匹配 (${filtered.length})` : `播放全部 (${tracks.length})`;
  return `
    <button id="detail-play-all-btn" class="play-all-pill ${enterCls}" ${filtered.length === 0 ? 'disabled' : ''} onclick="playDetailAll()">${ICONS.playRounded(13)} ${playLabel}</button>
    <span id="detail-track-count" class="detail-sticky-count ${enterCls}">${countText}</span>
  `;
}

function playDetailAll() {
  const tracks = getDetailTracks();
  const filtered = filterTracksByQuery(tracks, state.detailSearchQuery);
  if (filtered.length === 0) return;
  playCollection(filtered.map(t => t.id));
}

function updateDetailBody() {
  if (!detailTransitionSettled) return;
  const tracks = getDetailTracks();
  const hasTracks = resultFeedback.detail.status === 'normal';
  const searchPill = document.getElementById('detail-search-pill');
  const showSearchBtn = resultFeedback.detail.status !== 'empty' && resultFeedback.detail.status !== 'error';
  if (searchPill) searchPill.hidden = !showSearchBtn;
  if (!showSearchBtn && state.detailSearchOpen) {
    setDetailSearchOpen(false, { auto: true, clearQuery: true });
  }
  const actions = document.getElementById('detail-sticky-actions');
  if (actions) {
    actions.innerHTML = hasTracks ? detailStickyHeaderHtml(tracks, true) : '';
  }
  const box = document.getElementById('detail-track-list');
  if (box) {
    box.innerHTML = hasTracks && !(state.detailSearchQuery || '').trim()
      ? `<div class="detail-list-fade">${detailTrackListHtml()}</div>`
      : detailTrackListHtml();
  }
  const scroller = document.querySelector('#overlay-detail .detail-scroll');
  if (scroller) onDetailScroll(scroller.scrollTop);
}

function setDetailSearchOpen(next, { auto = false, focus = false, clearQuery = false } = {}) {
  state.detailSearchOpen = next;
  const bar = document.getElementById('detail-top-bar');
  const input = document.getElementById('detail-filter-input');
  const trigger = document.getElementById('detail-search-btn');
  if (bar) bar.classList.toggle('search-open', next);
  if (trigger) trigger.setAttribute('aria-expanded', String(next));
  if (!next) {
    if (clearQuery) {
      state.detailSearchQuery = '';
      if (input) input.value = '';
      updateDetailTrackList();
    }
    if (input && !auto) input.blur();
  } else if (focus && input) {
    setTimeout(() => input.focus(), 80);
  }
}

function onDetailScroll(scrollTop) {
  const overlay = document.getElementById('overlay-detail');
  const hero = overlay?.querySelector('.detail-hero');
  const heroH = hero ? hero.offsetHeight : 320;
  // 面板顶部从 (heroH - 16) 滑到顶栏底边 (84px) 的总行程
  const sheetTravel = Math.max(120, heroH - 100);
  // 顶栏背景提前出现（上滑 ~10% 行程即开始），并在整段行程内拉长平滑渐现
  const fadeStart = Math.round(sheetTravel * 0.10);
  const fadeEnd = Math.max(fadeStart + 140, sheetTravel - 8);
  const progress = Math.max(0, Math.min(1, (scrollTop - fadeStart) / (fadeEnd - fadeStart)));
  // 底层固定封面信息随面板上滑柔和淡暗，增强纵深遮盖感
  const heroDim = Math.max(0, Math.min(1, scrollTop / sheetTravel));
  // 面板顶部圆角在后半程接近顶栏时平滑从 20px 归零到 0px，杜绝圆角顶撞/拼接标题栏
  const radiusProgress = Math.max(0, Math.min(1, (scrollTop - sheetTravel * 0.62) / Math.max(48, sheetTravel * 0.38)));
  const sheetRadius = (20 * (1 - radiusProgress)).toFixed(1);

  const topBar = document.getElementById('detail-top-bar');
  if (topBar) {
    topBar.style.setProperty('--detail-scroll-progress', progress.toFixed(3));
  }
  if (overlay) {
    overlay.style.setProperty('--detail-hero-dim', heroDim.toFixed(3));
    overlay.style.setProperty('--detail-sheet-radius', `${sheetRadius}px`);
  }
  const scrolled = progress >= 0.55;
  const stuck = scrollTop >= sheetTravel;
  topBar?.classList.toggle('scrolled', scrolled);
  document.getElementById('detail-sticky-actions')?.classList.toggle('is-stuck', stuck);
  document.getElementById('phone')?.classList.toggle('detail-scrolled', scrolled);

  const collapseThreshold = 120;
  const restoreThreshold = 40;
  const input = document.getElementById('detail-filter-input');
  const hasQuery = Boolean((state.detailSearchQuery || '').trim());
  const isFocused = Boolean(input && document.activeElement === input);

  if (scrollTop > collapseThreshold) {
    if (state.detailSearchOpen && !hasQuery && !isFocused && !state.detailSearchManualOpen) {
      state.detailSearchAutoCollapsed = true;
      setDetailSearchOpen(false, { auto: true });
    }
  } else if (scrollTop <= restoreThreshold) {
    state.detailSearchManualOpen = false;
    if (state.detailSearchAutoCollapsed && !state.detailSearchManualCollapse && !state.detailSearchOpen) {
      state.detailSearchAutoCollapsed = false;
      setDetailSearchOpen(true, { auto: true, focus: false });
    }
  }
}

function detailTrackListHtml() {
  const hasTracks = resultFeedback.detail.status === 'normal';
  if (!hasTracks) return renderResultFeedback('detail');
  const filtered = filterTracksByQuery(getDetailTracks(), state.detailSearchQuery);
  if (filtered.length === 0) {
    return filterEmptyHtml('没有找到匹配的歌曲');
  }
  return filtered.map((t, i) => trackRowHtml(t, i, false, false)).join('');
}

function filterEmptyHtml(message) {
  return `<div class="state-box compact" role="status">
    <div class="state-icon" aria-hidden="true">${ICONS.searchRounded(24, 'currentColor')}</div>
    <p class="state-title">${message}</p><p class="state-desc">换个歌名、歌手或专辑关键词试试看。</p>
  </div>`;
}

function updateDetailTrackList() {
  const box = document.getElementById('detail-track-list');
  if (box) box.innerHTML = detailTrackListHtml();
  const tracks = getDetailTracks();
  if (resultFeedback.detail.status !== 'normal') return;
  const hasQuery = Boolean((state.detailSearchQuery || '').trim());
  const filteredCount = filterTracksByQuery(tracks, state.detailSearchQuery).length;
  const countEl = document.getElementById('detail-track-count');
  if (countEl) {
    countEl.textContent = hasQuery ? `匹配 ${filteredCount} / ${tracks.length} 首` : `共 ${tracks.length} 首`;
  }
  const playBtn = document.getElementById('detail-play-all-btn');
  if (playBtn) {
    playBtn.disabled = filteredCount === 0;
    playBtn.innerHTML = `${ICONS.playRounded(13)} ${hasQuery ? `播放匹配 (${filteredCount})` : `播放全部 (${tracks.length})`}`;
  }
}

function handleDetailSearchInput(val) {
  state.detailSearchQuery = val;
  updateDetailTrackList();
}

function handleDetailSearchClear() {
  const input = document.getElementById('detail-filter-input');
  if (state.detailSearchQuery) {
    state.detailSearchQuery = '';
    if (input) { input.value = ''; input.focus(); }
    updateDetailTrackList();
  } else {
    toggleDetailSearch(false);
  }
}

function toggleDetailSearch(force) {
  const next = typeof force === 'boolean' ? force : !state.detailSearchOpen;
  const scroller = document.querySelector('#overlay-detail .detail-scroll');
  const scrollTop = scroller ? scroller.scrollTop : 0;
  if (next) {
    state.detailSearchAutoCollapsed = false;
    state.detailSearchManualCollapse = false;
    if (scrollTop > 120) state.detailSearchManualOpen = true;
    setDetailSearchOpen(true, { auto: false, focus: true });
  } else {
    state.detailSearchAutoCollapsed = false;
    state.detailSearchManualCollapse = true;
    state.detailSearchManualOpen = false;
    setDetailSearchOpen(false, { auto: false, clearQuery: true });
  }
}

function formatDetailDesc(raw) {
  return String(raw || '')
    .replace(/\r\n?/g, '\n')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

let detailDescAnimTimer = null;
function toggleDetailDesc() {
  clearTimeout(detailDescAnimTimer);
  const next = !state.detailDescExpanded;
  state.detailDescExpanded = next;
  const body = document.getElementById('detail-desc-body');
  const desc = document.getElementById('detail-desc-text');
  const btn = document.getElementById('detail-desc-toggle');
  if (btn) {
    btn.setAttribute('aria-expanded', String(next));
    btn.setAttribute('aria-label', next ? '收起歌单简介' : '展开全部歌单简介');
  }
  if (!body || !desc) return;
  if (reduceMotion.matches) {
    desc.classList.toggle('clamped', !next);
    body.style.maxHeight = next ? 'none' : '68px';
    const scroller = document.querySelector('#overlay-detail .detail-scroll');
    if (scroller) onDetailScroll(scroller.scrollTop);
    return;
  }
  const collapsedH = 68;
  if (next) {
    const fromH = body.getBoundingClientRect().height || collapsedH;
    desc.classList.remove('clamped');
    const toH = desc.scrollHeight;
    body.style.maxHeight = fromH + 'px';
    void body.offsetHeight;
    body.style.maxHeight = toH + 'px';
    detailDescAnimTimer = setTimeout(() => {
      if (state.detailDescExpanded) body.style.maxHeight = 'none';
      const scroller = document.querySelector('#overlay-detail .detail-scroll');
      if (scroller) onDetailScroll(scroller.scrollTop);
    }, 370);
  } else {
    const fromH = body.scrollHeight;
    body.style.maxHeight = fromH + 'px';
    void body.offsetHeight;
    body.style.maxHeight = collapsedH + 'px';
    detailDescAnimTimer = setTimeout(() => {
      if (!state.detailDescExpanded) desc.classList.add('clamped');
      const scroller = document.querySelector('#overlay-detail .detail-scroll');
      if (scroller) onDetailScroll(scroller.scrollTop);
    }, 370);
  }
}

function renderDetail() {
  const el = document.getElementById('overlay-detail');
  const phone = document.getElementById('phone');
  const p = state.selectedDetailPlaylist;
  cancelAnimationFrame(detailRevealRaf);
  el.classList.toggle('active', Boolean(p));
  phone?.classList.toggle('detail-immersive', Boolean(p));
  if (!p) {
    clearDetailTransitionTimer();
    detailTransitionSettled = false;
    state.detailDescExpanded = false;
    el.classList.remove('hero-revealed');
    phone?.classList.remove('detail-scrolled');
    return;
  }
  state.detailDescExpanded = false;
  el.classList.remove('hero-revealed');
  el.style.setProperty('--detail-hero-dim', '0');
  el.style.setProperty('--detail-sheet-radius', '20px');
  phone?.classList.remove('detail-scrolled');

  const hasTracks = detailTransitionSettled && resultFeedback.detail.status === 'normal';
  const showSearchBtn = resultFeedback.detail.status !== 'empty' && resultFeedback.detail.status !== 'error';
  const isSearchOpen = showSearchBtn && state.detailSearchOpen;
  const isFavPlaylist = state.favoriteSongListIds.includes(p.id);

  el.innerHTML = `
    <div id="detail-top-bar" class="top-nav-bar detail-top-bar ${isSearchOpen ? 'search-open' : ''}">
      <button class="icon-btn" onclick="closeDetail()" aria-label="返回">${ICONS.backRounded}</button>
      <div class="detail-search-slot">
        <span class="detail-nav-title">${maybeLong(p.name)}</span>
        <div id="detail-search-pill" class="detail-search-pill" ${showSearchBtn ? '' : 'hidden'}>
          <button id="detail-search-btn" type="button" class="detail-search-trigger" onclick="toggleDetailSearch(true)" aria-label="歌单内搜索" aria-expanded="${isSearchOpen}" title="歌单内搜索">${ICONS.searchRounded(18)}</button>
          <input id="detail-filter-input" class="detail-search-input" type="text" value="${escapeHtml(state.detailSearchQuery)}" placeholder="搜索歌名、歌手或专辑..." aria-label="歌单内搜索" oninput="handleDetailSearchInput(this.value)" onkeydown="if(event.key==='Escape')toggleDetailSearch(false)" />
          <button type="button" class="detail-search-clear" onclick="handleDetailSearchClear()" aria-label="清空或收起搜索">${ICONS.closeRounded}</button>
        </div>
      </div>
      <button id="detail-fav-btn" class="icon-btn ${isFavPlaylist ? 'fav-active' : ''}" onclick="toggleFavoriteSongList('${p.id}')" aria-label="${isFavPlaylist ? '取消收藏歌单' : '收藏歌单'}" title="${isFavPlaylist ? '取消收藏歌单' : '收藏歌单'}">${ICONS.heartAction(isFavPlaylist)}</button>
    </div>
    <div class="overlay-scroll detail-scroll" onscroll="onDetailScroll(this.scrollTop)">
      <div class="detail-hero">
        <div class="detail-hero-backdrop" aria-hidden="true"></div>
        ${coverHtml(p.grad, 'detail-hero-cover').replace('class="cover ', 'id="detail-hero-cover" class="cover ')}
        <div class="detail-hero-scrim" aria-hidden="true"></div>
        <div class="detail-hero-info">
          <div class="detail-hero-pills">
            ${p.playCount ? `<span id="detail-hero-playcount" class="detail-hero-pill">${ICONS.headphonesRounded(11)}<span>${escapeHtml(p.playCount)}</span></span>` : ''}
            ${p.platform ? `<span class="detail-hero-pill platform-pill">${escapeHtml(p.platform)}</span>` : ''}
          </div>
          <h3 id="detail-hero-title" class="detail-title">${maybeLong(p.name)}</h3>
          <div class="detail-meta">${escapeHtml(p.author)}</div>
          <div class="detail-desc-wrap">
            <div id="detail-desc-body" class="detail-desc-body">
              <div id="detail-desc-text" class="detail-desc clamped">${escapeHtml(formatDetailDesc(p.desc))}</div>
            </div>
            <button id="detail-desc-toggle" type="button" class="detail-desc-toggle" hidden aria-expanded="false" aria-label="展开全部歌单简介" onclick="toggleDetailDesc()">${ICONS.chevronDown}</button>
          </div>
        </div>
      </div>
      <div class="detail-body">
        <div id="detail-sticky-actions" class="detail-sticky-actions">${hasTracks ? detailStickyHeaderHtml(getDetailTracks(), false) : ''}</div>
        <div id="detail-track-list">${detailTransitionSettled ? detailTrackListHtml() : '<div style="height:240px;"></div>'}</div>
        <div class="detail-scroll-spacer"></div>
      </div>
    </div>
  `;
  const descBody = document.getElementById('detail-desc-body');
  const descEl = document.getElementById('detail-desc-text');
  const toggleBtn = document.getElementById('detail-desc-toggle');
  if (descEl && toggleBtn) {
    const overflows = descEl.scrollHeight > descEl.clientHeight + 1;
    toggleBtn.hidden = !overflows;
    if (descBody) descBody.style.maxHeight = overflows ? '68px' : 'none';
  }
  void el.offsetWidth;
  detailRevealRaf = requestAnimationFrame(() => {
    detailRevealRaf = requestAnimationFrame(() => {
      if (state.selectedDetailPlaylist) el.classList.add('hero-revealed');
    });
  });
  if (typeof renderWeakQualityHint === 'function') {
    renderWeakQualityHint(currentTrack());
  }
}

let sharedCoverCleanup = null;
function runSharedRectFlip(fromEl, toEl, fromRadius, toRadius, gradIdx, durationMs, onDone, hostEl = null) {
  if (sharedCoverCleanup) { sharedCoverCleanup(); sharedCoverCleanup = null; }
  const container = hostEl || document.getElementById('phone');
  const hostRect = container.getBoundingClientRect();
  const r1 = fromEl.getBoundingClientRect();
  const r2 = toEl.getBoundingClientRect();
  if (r1.width === 0 || r2.width === 0) { onDone(); return; }

  const isUnderlay = Boolean(hostEl);
  const ghost = document.createElement('div');
  ghost.className = isUnderlay ? 'shared-cover-ghost detail-underlay' : 'shared-cover-ghost';
  ghost.style.background = playlistArt[gradIdx];

  ghost.style.left = (r1.left - hostRect.left) + 'px';
  ghost.style.top = (r1.top - hostRect.top) + 'px';
  ghost.style.width = r1.width + 'px';
  ghost.style.height = r1.height + 'px';
  ghost.style.borderRadius = fromRadius + 'px';
  if (!isUnderlay) ghost.style.boxShadow = '0 8px 24px rgba(18, 19, 22, 0.16)';
  container.appendChild(ghost);

  fromEl.style.opacity = '0';
  toEl.style.opacity = '0';

  ghost.getBoundingClientRect();
  ghost.style.transition = `all ${durationMs}ms var(--ease-emphasized)`;
  ghost.style.left = (r2.left - hostRect.left) + 'px';
  ghost.style.top = (r2.top - hostRect.top) + 'px';
  ghost.style.width = r2.width + 'px';
  ghost.style.height = r2.height + 'px';
  ghost.style.borderRadius = toRadius + 'px';
  if (!isUnderlay) ghost.style.boxShadow = 'var(--shadow-cover)';

  let removeRaf = 0;
  const cleanup = (graceful = false) => {
    clearTimeout(timer);
    cancelAnimationFrame(removeRaf);
    fromEl.style.opacity = '';
    toEl.style.opacity = '';
    if (graceful) {
      removeRaf = requestAnimationFrame(() => ghost.remove());
    } else {
      ghost.remove();
    }
    if (sharedCoverCleanup === cleanup) sharedCoverCleanup = null;
  };
  const timer = setTimeout(() => {
    cleanup(true);
    onDone();
  }, durationMs);
  sharedCoverCleanup = cleanup;
}

let sharedTitleCleanup = null;
function runSharedTitleFlip(fromEl, toEl, durationMs) {
  if (sharedTitleCleanup) { sharedTitleCleanup(); sharedTitleCleanup = null; }
  if (!fromEl || !toEl || reduceMotion.matches) return;
  const phone = document.getElementById('phone');
  const phoneRect = phone.getBoundingClientRect();
  const r1 = fromEl.getBoundingClientRect();
  const r2 = toEl.getBoundingClientRect();
  if (r1.width === 0 || r2.width === 0) return;

  const s1 = getComputedStyle(fromEl);
  const s2 = getComputedStyle(toEl);
  const fs1 = parseFloat(s1.fontSize) || 14;
  const fs2 = parseFloat(s2.fontSize) || 20;
  const dx = r2.left - r1.left;
  const dy = (r2.top + r2.height / 2) - (r1.top + r1.height / 2);

  const createGhost = (text, rect, style) => {
    const g = document.createElement('div');
    g.className = 'shared-title-ghost';
    g.textContent = text;
    g.style.transformOrigin = 'left center';
    g.style.left = (rect.left - phoneRect.left) + 'px';
    g.style.top = (rect.top - phoneRect.top) + 'px';
    g.style.width = rect.width + 'px';
    g.style.fontSize = style.fontSize;
    g.style.lineHeight = style.lineHeight;
    g.style.fontWeight = style.fontWeight;
    g.style.color = style.color;
    g.style.letterSpacing = style.letterSpacing;
    g.style.textShadow = style.textShadow;
    return g;
  };

  const ghostFrom = createGhost(fromEl.textContent, r1, s1);
  const ghostTo = createGhost(toEl.textContent, r2, s2);
  ghostFrom.style.opacity = '1';
  ghostFrom.style.transform = 'translate3d(0,0,0) scale(1)';
  ghostTo.style.opacity = '0';
  ghostTo.style.transform = `translate3d(${-dx}px,${-dy}px,0) scale(${fs1 / fs2})`;

  phone.appendChild(ghostFrom);
  phone.appendChild(ghostTo);

  fromEl.style.opacity = '0';
  toEl.style.opacity = '0';

  let rafId = 0;
  let timer = 0;
  const cleanup = () => {
    cancelAnimationFrame(rafId);
    clearTimeout(timer);
    fromEl.style.opacity = '';
    toEl.style.opacity = '';
    ghostFrom.remove();
    ghostTo.remove();
    if (sharedTitleCleanup === cleanup) sharedTitleCleanup = null;
  };

  rafId = requestAnimationFrame(() => {
    const ease = 'var(--ease-emphasized)';
    const fadeOutMs = Math.round(durationMs * 0.48);
    const fadeInDelay = Math.round(durationMs * 0.18);
    const fadeInMs = Math.round(durationMs * 0.68);
    ghostFrom.style.transition = `transform ${durationMs}ms ${ease}, opacity ${fadeOutMs}ms ease-out`;
    ghostTo.style.transition = `transform ${durationMs}ms ${ease}, opacity ${fadeInMs}ms ease-out ${fadeInDelay}ms`;
    ghostFrom.style.transform = `translate3d(${dx}px,${dy}px,0) scale(${fs2 / fs1})`;
    ghostFrom.style.opacity = '0';
    ghostTo.style.transform = 'translate3d(0,0,0) scale(1)';
    ghostTo.style.opacity = '1';
  });
  timer = setTimeout(cleanup, durationMs + 34);
  sharedTitleCleanup = cleanup;
}

let sharedBadgeCleanup = null;
function runSharedBadgeFlip(fromEl, toEl, durationMs) {
  if (sharedBadgeCleanup) { sharedBadgeCleanup(); sharedBadgeCleanup = null; }
  if (!fromEl || !toEl || reduceMotion.matches) return;
  const phone = document.getElementById('phone');
  const phoneRect = phone.getBoundingClientRect();
  const r1 = fromEl.getBoundingClientRect();
  const r2 = toEl.getBoundingClientRect();
  if (r1.width === 0 || r2.width === 0 || r1.height === 0 || r2.height === 0) return;

  const s1 = getComputedStyle(fromEl);
  const s2 = getComputedStyle(toEl);
  const dx = r2.left - r1.left;
  const dy = r2.top - r1.top;
  const scaleUp = r2.height / r1.height;
  const scaleDown = r1.height / r2.height;

  const createGhost = (sourceEl, rect, style) => {
    const g = document.createElement('div');
    g.className = 'shared-badge-ghost';
    g.innerHTML = sourceEl.innerHTML;
    g.style.left = (rect.left - phoneRect.left) + 'px';
    g.style.top = (rect.top - phoneRect.top) + 'px';
    g.style.height = rect.height + 'px';
    g.style.padding = style.padding;
    g.style.gap = style.gap;
    g.style.borderRadius = style.borderRadius;
    g.style.background = style.backgroundColor;
    g.style.backdropFilter = style.backdropFilter;
    g.style.webkitBackdropFilter = style.webkitBackdropFilter || style.backdropFilter;
    g.style.color = style.color;
    g.style.fontSize = style.fontSize;
    g.style.lineHeight = style.lineHeight;
    g.style.fontWeight = style.fontWeight;
    return g;
  };

  const ghostFrom = createGhost(fromEl, r1, s1);
  const ghostTo = createGhost(toEl, r2, s2);
  ghostFrom.style.opacity = '1';
  ghostFrom.style.transform = 'translate3d(0,0,0) scale(1)';
  ghostTo.style.opacity = '0';
  ghostTo.style.transform = `translate3d(${-dx}px,${-dy}px,0) scale(${scaleDown})`;

  phone.appendChild(ghostFrom);
  phone.appendChild(ghostTo);

  fromEl.style.opacity = '0';
  toEl.style.opacity = '0';

  ghostFrom.getBoundingClientRect();
  const ease = 'var(--ease-emphasized)';
  const fadeOutMs = Math.round(durationMs * 0.65);
  ghostFrom.style.transition = `transform ${durationMs}ms ${ease}, opacity ${fadeOutMs}ms ease`;
  ghostTo.style.transition = `transform ${durationMs}ms ${ease}, opacity ${durationMs}ms ease`;

  ghostFrom.style.transform = `translate3d(${dx}px,${dy}px,0) scale(${scaleUp})`;
  ghostFrom.style.opacity = '0';
  ghostTo.style.transform = 'translate3d(0,0,0) scale(1)';
  ghostTo.style.opacity = '1';

  const cleanup = () => {
    clearTimeout(timer);
    fromEl.style.opacity = '';
    toEl.style.opacity = '';
    ghostFrom.remove();
    ghostTo.remove();
    if (sharedBadgeCleanup === cleanup) sharedBadgeCleanup = null;
  };
  const timer = setTimeout(cleanup, durationMs);
  sharedBadgeCleanup = cleanup;
}

function resetDetailSearchState() {
  state.detailSearchOpen = true;
  state.detailSearchQuery = '';
  state.detailSearchAutoCollapsed = false;
  state.detailSearchManualCollapse = false;
  state.detailSearchManualOpen = false;
}

function openDetail(id) {
  const playlist = PLAYLISTS.find(p => p.id === id) || PLAYLISTS[0];
  const sourceCover = document.querySelector(`[data-playlist-cover="${playlist.id}"]`);
  const sourceTitle = document.querySelector(`[data-playlist-title="${playlist.id}"]`);
  const sourceBadge = document.querySelector(`[data-playlist-playcount="${playlist.id}"]`);
  const cardRadius = state.playlistCols === 4 ? 12 : state.playlistCols === 3 ? 14 : 18;
  resetDetailSearchState();
  state.selectedDetailPlaylist = { ...playlist, platform: state.platformPlaylist };
  syncChromeVisibility();
  requestPlaylistDetail();
  const targetCover = document.getElementById('detail-hero-cover');
  const targetTitle = document.getElementById('detail-hero-title');
  const targetBadge = document.getElementById('detail-hero-playcount');
  const detailOverlay = document.getElementById('overlay-detail');
  if (sourceCover && targetCover) {
    runSharedRectFlip(sourceCover, targetCover, cardRadius, 0, playlist.grad, 240, () => {}, detailOverlay);
  }
}

function openSearchPlaylistDetail(id) {
  const playlist = searchPagination.playlist.items.find(p => p.id === id)
    || SEARCH_DEMO_PLAYLISTS.find(p => p.id === id)
    || SEARCH_DEMO_PLAYLISTS[0];
  const sourceCover = document.querySelector(`[data-search-playlist-cover="${playlist.id}"]`);
  resetDetailSearchState();
  state.selectedDetailPlaylist = { ...playlist, platform: getPlatformDisplayName(playlist.platform) };
  syncChromeVisibility();
  requestPlaylistDetail();
  const targetCover = document.getElementById('detail-hero-cover');
  const detailOverlay = document.getElementById('overlay-detail');
  if (sourceCover && targetCover) {
    runSharedRectFlip(sourceCover, targetCover, 12, 0, playlist.grad, 240, () => {}, detailOverlay);
  }
}

function closeDetail() {
  const playlist = state.selectedDetailPlaylist;
  const fromCover = document.getElementById('detail-hero-cover');
  const toCover = playlist && (getSearchOrigin()
    ? searchPage.querySelector(`[data-search-playlist-cover="${playlist.id}"]`)
    : discovery.querySelector(`[data-playlist-cover="${playlist.id}"]`));
  const isSearchCover = Boolean(toCover?.hasAttribute('data-search-playlist-cover'));
  const cardRadius = isSearchCover ? 12 : (state.playlistCols === 4 ? 12 : state.playlistCols === 3 ? 14 : 18);
  state.selectedDetailPlaylist = null;
  resetDetailSearchState();
  syncChromeVisibility();
  if (playlist && fromCover && toCover) {
    runSharedRectFlip(fromCover, toCover, 0, cardRadius, playlist.grad, 220, () => {});
  }
  renderDetail();
}

registerGlobals({
  clearDetailTransitionTimer,
  requestPlaylistDetail,
  getDetailTracks,
  detailStickyHeaderHtml,
  playDetailAll,
  updateDetailBody,
  setDetailSearchOpen,
  onDetailScroll,
  detailTrackListHtml,
  filterEmptyHtml,
  updateDetailTrackList,
  handleDetailSearchInput,
  handleDetailSearchClear,
  toggleDetailSearch,
  formatDetailDesc,
  toggleDetailDesc,
  renderDetail,
  runSharedRectFlip,
  runSharedTitleFlip,
  runSharedBadgeFlip,
  resetDetailSearchState,
  openDetail,
  openSearchPlaylistDetail,
  closeDetail,
});

export {
  clearDetailTransitionTimer,
  requestPlaylistDetail,
  getDetailTracks,
  detailStickyHeaderHtml,
  playDetailAll,
  updateDetailBody,
  setDetailSearchOpen,
  onDetailScroll,
  detailTrackListHtml,
  filterEmptyHtml,
  updateDetailTrackList,
  handleDetailSearchInput,
  handleDetailSearchClear,
  toggleDetailSearch,
  formatDetailDesc,
  toggleDetailDesc,
  renderDetail,
  runSharedRectFlip,
  runSharedTitleFlip,
  runSharedBadgeFlip,
  resetDetailSearchState,
  openDetail,
  openSearchPlaylistDetail,
  closeDetail,
};
