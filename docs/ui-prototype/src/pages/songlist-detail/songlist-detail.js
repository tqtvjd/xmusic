import './songlist-detail.css';
import { snowfall } from '../../components/Snowfall.js';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLAYLISTS, SEARCH_DEMO_PLAYLISTS, SEARCH_DEMO_TRACKS, playlistArt } from '../../state/mock/tracks.js';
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
  return SEARCH_DEMO_TRACKS.slice(0, 20);
}

// 时长不完整时只显示首数，避免把部分曲目的时长显示为总时长。
function detailTrackSummary(tracks, filtered) {
  if (state.detailSearchQuery.trim()) return `匹配 ${filtered.length} / ${tracks.length} 首`;
  const count = `共 ${tracks.length} 首`;
  if (!tracks.every(t => /^\d+:[0-5]\d$/.test(t.duration))) return count;
  const seconds = tracks.reduce((sum, track) => {
    const [m, s] = track.duration.split(':').map(Number);
    return sum + m * 60 + s;
  }, 0);
  return `${count}<span class="detail-duration"> · 约 ${Math.max(1, Math.round(seconds / 60))} 分钟</span>`;
}

function detailStickyHeaderHtml(tracks, animate = false) {
  const filtered = filterTracksByQuery(tracks, state.detailSearchQuery);
  const hasQuery = Boolean((state.detailSearchQuery || '').trim());
  const enterCls = animate ? 'detail-actions-enter' : '';
  const countText = detailTrackSummary(tracks, filtered);
  const playLabel = hasQuery ? '播放匹配' : '播放全部';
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
  if (bar) bar.classList.toggle('has-filter', Boolean(state.detailSearchQuery.trim()) && !clearQuery);
  if (!next) {
    if (clearQuery) {
      state.detailSearchQuery = '';
      if (input) input.value = '';
      updateDetailTrackList();
    }
    if (input && !auto) input.blur();
  } else if (focus && input) {
    input.focus();
  }
}

function onDetailScroll(scrollTop) {
  const overlay = document.getElementById('overlay-detail');
  const hero = overlay?.querySelector('.detail-hero');
  const heroH = hero ? hero.offsetHeight : 320;
  // 面板顶部从 (heroH - 16) 滑到顶栏底边 (84px) 的总行程
  const sheetTravel = Math.max(120, heroH - 100);
  // 顶栏背景提前出现（上滑 ~10% 行程即开始），并在整段行程内拉长平滑渐现
  const reading = hero?.classList.contains('reading');
  const fadeStart = reading ? 0 : Math.round(sheetTravel * 0.10);
  const fadeEnd = reading ? 40 : Math.max(fadeStart + 140, sheetTravel - 8);
  const progress = Math.max(0, Math.min(1, (scrollTop - fadeStart) / (fadeEnd - fadeStart)));
  // 底层固定封面信息随面板上滑柔和淡暗，增强纵深遮盖感
  const heroDim = reading ? 0 : Math.max(0, Math.min(1, scrollTop / sheetTravel));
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
  const filtered = filterTracksByQuery(tracks, state.detailSearchQuery);
  const countEl = document.getElementById('detail-track-count');
  if (countEl) {
    countEl.innerHTML = detailTrackSummary(tracks, filtered);
  }
  const playBtn = document.getElementById('detail-play-all-btn');
  if (playBtn) {
    playBtn.disabled = filtered.length === 0;
    playBtn.innerHTML = `${ICONS.playRounded(13)} ${hasQuery ? '播放匹配' : '播放全部'}`;
  }
}

function handleDetailSearchInput(val) {
  state.detailSearchQuery = val;
  document.getElementById('detail-top-bar')?.classList.toggle('has-filter', Boolean(val.trim()));
  updateDetailTrackList();
}

function handleDetailSearchClear() {
  const input = document.getElementById('detail-filter-input');
  if (state.detailSearchQuery) {
    if (input) { input.value = ''; input.focus(); }
    handleDetailSearchInput('');
  } else {
    toggleDetailSearch(false);
  }
}

function toggleDetailSearch(force) {
  const next = force ?? !state.detailSearchOpen;
  setDetailSearchOpen(next, { focus: next });
  if (!next) document.getElementById('detail-search-btn')?.focus();
}

function formatDetailDesc(raw) {
  return String(raw || '')
    .replace(/\r\n?/g, '\n')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

let descAnimation = null;
function toggleDetailDesc() {
  const body = document.getElementById('detail-desc-body');
  const desc = document.getElementById('detail-desc-text');
  const btn = document.getElementById('detail-desc-toggle');
  if (!body || !desc || !btn || btn.hidden) return;
  const next = !state.detailDescExpanded;
  state.detailDescExpanded = next;
  const duration = next ? 340 : 280;
  btn.style.setProperty('--desc-duration', duration + 'ms');
  btn.setAttribute('aria-expanded', String(next));
  btn.setAttribute('aria-label', next ? '收起歌单简介' : '展开全部歌单简介');

  // 反向点击从当前帧接续。只在收起完成后恢复省略号。
  const from = body.offsetHeight;
  const hero = body.closest('.detail-hero');
  const scroller = body.closest('.detail-scroll');
  const initialScroll = scroller.scrollTop;
  hero.classList.add('reading');
  descAnimation?.cancel();
  desc.classList.toggle('clamped', !next);
  const to = desc.offsetHeight;
  const finish = () => {
    descAnimation = null;
    desc.classList.toggle('clamped', !next);
    hero.classList.toggle('reading', next);
    if (!next) scroller.scrollTop = 0;
    onDetailScroll(scroller.scrollTop);
  };
  if (reduceMotion.matches || from === to) return finish();
  desc.classList.remove('clamped');
  descAnimation = body.animate(
    [{ height: from + 'px' }, { height: to + 'px' }],
    { duration, easing: 'cubic-bezier(.4,0,.2,1)', fill: 'forwards' }
  );
  const animation = descAnimation;
  if (!next && initialScroll > 0) {
    const follow = () => {
      if (animation !== descAnimation) return;
      const progress = animation.effect.getComputedTiming().progress ?? 0;
      scroller.scrollTop = initialScroll * (1 - progress);
      if (progress < 1) requestAnimationFrame(follow);
    };
    requestAnimationFrame(follow);
  }
  animation.onfinish = () => {
    if (animation !== descAnimation) return;
    animation.cancel();
    finish();
  };
}

// 容器、底栏和标题的时长不同。等待真实的入场动画，避免快速返回后点亮旧封面。
async function enableDetailScene(overlay, phone) {
  const hero = overlay.querySelector('.detail-hero');
  const playlist = state.selectedDetailPlaylist;
  while (hero?.isConnected && playlist && state.selectedDetailPlaylist === playlist) {
    const entering = [
      ...phone.getAnimations().filter(a => a.transitionProperty === '--dock-progress'),
      ...overlay.getAnimations({ subtree:true })
    ].filter(a => a.playState === 'running' && a.effect.getComputedTiming().endTime < Infinity);
    if (!entering.length) {
      hero.classList.add('scene-ready');
      return;
    }
    await Promise.allSettled(entering.map(a => a.finished));
  }
}

function renderDetail() {
  descAnimation?.cancel();
  descAnimation = null;
  const el = document.getElementById('overlay-detail');
  const phone = document.getElementById('phone');
  const p = state.selectedDetailPlaylist;
  cancelAnimationFrame(detailRevealRaf);
  if (p) {
    clearDetailContainerTransform();
  }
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
  const desc = formatDetailDesc(p.desc);
  const normalize = value => String(value || '').replace(/[\s·•|｜—–-]+/gu, '');
  const title = normalize(p.name);
  const author = normalize(p.author);
  const showDesc = desc && ![title, author, title + author, author + title].includes(normalize(desc));

  el.innerHTML = `
    <div id="detail-top-bar" class="top-nav-bar detail-top-bar ${isSearchOpen ? 'search-open' : ''} ${state.detailSearchQuery.trim() ? 'has-filter' : ''}">
      <button class="icon-btn" onclick="closeDetail()" aria-label="返回">${ICONS.backRounded}</button>
      <div class="detail-search-slot">
        <span class="detail-nav-title">${maybeLong(p.name)}</span>
        <div id="detail-search-pill" class="detail-search-pill" ${showSearchBtn ? '' : 'hidden'}>
          <button id="detail-search-btn" type="button" class="detail-search-trigger" onclick="toggleDetailSearch()" aria-label="歌单内搜索" aria-expanded="${isSearchOpen}" title="歌单内搜索">${ICONS.searchRounded(18)}</button>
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
        ${snowfall}
        <div class="detail-hero-scrim" aria-hidden="true"></div>
        <div class="detail-hero-info">
          <div class="detail-hero-pills">
            ${p.playCount ? `<span id="detail-hero-playcount" class="detail-hero-pill">${ICONS.headphonesRounded(11)}<span>${escapeHtml(p.playCount)}</span></span>` : ''}
            ${p.platform ? `<span class="detail-hero-pill platform-pill">${escapeHtml(p.platform)}</span>` : ''}
          </div>
          <h3 id="detail-hero-title" class="detail-title">${maybeLong(p.name)}</h3>
          <div class="detail-meta">${escapeHtml(p.author)}</div>
          ${showDesc ? `<div class="detail-desc-wrap">
            <div id="detail-desc-body" class="detail-desc-body">
              <div id="detail-desc-text" class="detail-desc clamped">${escapeHtml(desc)}</div>
            </div>
            <button id="detail-desc-toggle" type="button" class="detail-desc-toggle" hidden aria-expanded="false" aria-label="展开全部歌单简介" onclick="toggleDetailDesc()">${ICONS.chevronDown}</button>
          </div>` : ''}
        </div>
      </div>
      <div class="detail-body">
        <div id="detail-sticky-actions" class="detail-sticky-actions">${hasTracks ? detailStickyHeaderHtml(getDetailTracks(), false) : ''}</div>
        <div id="detail-track-list">${detailTransitionSettled ? detailTrackListHtml() : '<div style="height:240px;"></div>'}</div>
        <div class="detail-scroll-spacer"></div>
      </div>
    </div>
  `;
  const descEl = document.getElementById('detail-desc-text');
  const toggleBtn = document.getElementById('detail-desc-toggle');
  if (descEl && toggleBtn) {
    const overflows = descEl.scrollHeight > descEl.clientHeight + 1;
    toggleBtn.hidden = !overflows;
  }
  void el.offsetWidth;
  detailRevealRaf = requestAnimationFrame(() => {
    detailRevealRaf = requestAnimationFrame(() => {
      if (state.selectedDetailPlaylist) {
        el.classList.add('hero-revealed');
        enableDetailScene(el, phone);
      }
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
  state.detailSearchOpen = false;
  state.detailSearchQuery = '';

}

let detailContainerCleanup = null;
function clearDetailContainerTransform() {
  if (detailContainerCleanup) {
    detailContainerCleanup();
    detailContainerCleanup = null;
  }
}

function runDetailContainerTransform(sourceEl, cardRadius, direction = 'open', onDone = null) {
  clearDetailContainerTransform();
  if (sharedCoverCleanup) { sharedCoverCleanup(); sharedCoverCleanup = null; }
  const el = document.getElementById('overlay-detail');
  const phone = document.getElementById('phone');
  const closing = direction === 'close';
  const src = sourceEl?.getBoundingClientRect();
  if (!el || !phone || reduceMotion.matches || (!src?.width && !closing)) {
    onDone?.();
    return;
  }

  // 首页与歌单读取同一个连续进度。中途返回时直接沿当前几何位置缩回。
  const frame = phone.getBoundingClientRect();
  const scale = src?.width ? Math.max(.15, Math.min(1, src.width / frame.width)) : .96;
  const dx = src?.width ? src.left - frame.left : 0;
  const dy = src?.width ? src.top - frame.top : 0;
  const bottom = src?.width ? Math.max(0, frame.height - src.height / scale) : 0;
  const offset = n => `calc(${n}px * (1 - var(--dock-progress)))`;
  el.classList.add('container-morphing');
  el.classList.toggle('container-closing', closing && Boolean(src?.width));
  el.style.transition = 'none';
  el.style.transformOrigin = src?.width ? '0 0' : 'center';
  el.style.transform = `translate3d(${offset(dx)},${offset(dy)},0) scale(calc(${scale} + ${1 - scale} * var(--dock-progress)))`;
  el.style.clipPath = `inset(0 0 ${offset(bottom)} 0 round ${offset(cardRadius / scale)})`;
  el.style.opacity = src?.width ? 'clamp(0, calc(var(--dock-progress) * 4), 1)' : 'var(--dock-progress)';

  // 从搜索等二级页进入时底栏保持展开，局部动画沿用路由时长与曲线。
  let local;
  const nested = getSearchOrigin() || state.showFavoritesOverlay;
  const route = !nested && phone.getAnimations().find(a => a.transitionProperty === '--dock-progress');
  if (nested) {
    const style = getComputedStyle(phone);
    local = el.animate({ '--dock-progress': closing ? [1, 0] : [0, 1] }, {
      duration: parseFloat(style.getPropertyValue('--route-time')),
      easing: style.getPropertyValue('--route-ease'),
      fill: 'both'
    });
  }

  function cleanup() {
    local?.cancel();
    el.classList.remove('container-morphing', 'container-closing');
    el.style.transform = '';
    el.style.transformOrigin = '';
    el.style.clipPath = '';
    el.style.opacity = '';
    // 先让详情页回到最终可见状态，再恢复默认转场，避免退出后额外闪烁。
    void el.offsetWidth;
    el.style.transition = '';
  }
  function finish() {
    if (detailContainerCleanup !== cleanup) return;
    detailContainerCleanup = null;
    onDone?.();
    cleanup();
  }
  detailContainerCleanup = cleanup;
  const motion = route || local;
  if (motion) motion.finished.then(finish, finish);
  else finish();
}

function openDetail(id) {
  const playlist = PLAYLISTS.find(p => p.id === id) || PLAYLISTS[0];
  const sourceCover = document.querySelector(`[data-playlist-cover="${playlist.id}"]`);
  const sourceCard = sourceCover?.closest('.playlist-card') || sourceCover;
  const cardRadius = sourceCover?.closest('.playlist-feature') ? 14 : state.playlistCols === 4 ? 12 : state.playlistCols === 3 ? 14 : 18;
  resetDetailSearchState();
  state.selectedDetailPlaylist = { ...playlist, platform: state.platformPlaylist };
  syncChromeVisibility(320);
  requestPlaylistDetail();
  runDetailContainerTransform(sourceCard, cardRadius, 'open');
}

function openSearchPlaylistDetail(id) {
  const playlist = searchPagination.playlist.items.find(p => p.id === id)
    || SEARCH_DEMO_PLAYLISTS.find(p => p.id === id)
    || SEARCH_DEMO_PLAYLISTS[0];
  const sourceCover = document.querySelector(`[data-search-playlist-cover="${playlist.id}"]`);
  resetDetailSearchState();
  state.selectedDetailPlaylist = { ...playlist, platform: getPlatformDisplayName(playlist.platform) };
  syncChromeVisibility(320);
  requestPlaylistDetail();
  runDetailContainerTransform(sourceCover, 12, 'open');
}

function closeDetail() {
  const playlist = state.selectedDetailPlaylist;
  if (!playlist) return;
  document.querySelector('#overlay-detail .detail-hero')?.classList.remove('scene-ready');
  const scroller = document.querySelector('#overlay-detail .detail-scroll');
  const scrolledFar = Boolean(scroller && scroller.scrollTop > 120);
  const toCover = playlist && (getSearchOrigin()
    ? searchPage.querySelector(`[data-search-playlist-cover="${playlist.id}"]`)
    : discovery.querySelector(`[data-playlist-cover="${playlist.id}"]`));
  const isSearchCover = Boolean(toCover?.hasAttribute('data-search-playlist-cover'));
  const cardRadius = isSearchCover ? 12 : toCover?.closest('.playlist-feature') ? 14 : (state.playlistCols === 4 ? 12 : state.playlistCols === 3 ? 14 : 18);
  const targetEl = scrolledFar ? null : (toCover?.closest('.playlist-card') || toCover);
  state.selectedDetailPlaylist = null;
  resetDetailSearchState();
  syncChromeVisibility(targetEl ? 300 : 220);
  runDetailContainerTransform(targetEl, cardRadius, 'close', () => {
    if (!state.selectedDetailPlaylist) {
      renderDetail();
    }
  });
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
