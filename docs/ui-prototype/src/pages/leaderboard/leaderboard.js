import './leaderboard.css';
import { homeScene } from '../../components/HomeScene.js';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { PLATFORM_DISCOVER_CONFIG, TRACKS } from '../../state/mock/tracks.js';
import { state } from '../../state/store.js';

const resultFeedback = {
  playlist: { status: 'normal', timer: null, skeleton: renderPlaylistSkeleton, loading: '正在加载歌单', empty: '当前筛选暂无歌单',
    icon: '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><rect x="4" y="4" width="6" height="6" rx="1.5"/><rect x="14" y="4" width="6" height="6" rx="1.5"/><rect x="4" y="14" width="6" height="6" rx="1.5"/><rect x="14" y="14" width="6" height="6" rx="1.5"/></svg>',
    emptyHint: '试试其他筛选条件或切换平台。', error: '歌单广场加载失败', retry: 'requestPlaylist(true)' },
  detail: { status: 'normal', timer: null, skeletons: 6, loading: '正在加载歌单曲目', empty: '歌单暂无曲目',
    icon: '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><path d="M4.5 6h15M4.5 12h15M4.5 18h9"/></svg>',
    emptyHint: '可以返回歌单广场查看其他歌单。', error: '歌单曲目加载失败', retry: 'requestPlaylistDetail(true)' },
  search: { status: 'normal', timer: null, skeletons: 6, skeleton: () => renderSearchSkeleton(), loading: '正在搜索', empty: '未找到相关结果',
    icon: ICONS.searchRounded(24, 'currentColor'),
    emptyHint: '试试其他关键词或切换搜索平台。', error: '搜索请求失败', retry: 'triggerHtmlSearch(true)' },
  leaderboard: { status: 'normal', timer: null, skeletons: 7, loading: '正在加载榜单曲目', empty: '榜单暂无曲目',
    icon: '<svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><rect x="3" y="12" width="4" height="8" rx="1.5"/><rect x="10" y="4" width="4" height="16" rx="1.5"/><rect x="17" y="9" width="4" height="11" rx="1.5"/></svg>',
    emptyHint: '可以切换到其他榜单看看。', error: '榜单加载失败', retry: 'requestLeaderboard(true)' }
};

function renderResultFeedback(page) {
  const result = resultFeedback[page];
  if (result.status === 'loading') {
    const skeleton = result.skeleton?.() ?? renderSkeletonRows(result.skeletons);
    return `<div role="status" aria-label="${result.loading}" aria-busy="true">${skeleton}</div>`;
  }
  if (result.status === 'empty') {
    return `<div class="state-box" role="status">
      <div class="state-icon" aria-hidden="true">${result.icon}</div>
      <p class="state-title">${result.empty}</p>
      <p class="state-desc">${result.emptyHint}</p>
    </div>`;
  }
  if (result.status === 'error') {
    return `<div class="state-box result-error">
      <div class="state-icon" aria-hidden="true"><svg width="24" height="24" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"><circle cx="12" cy="12" r="9"/><path d="M12 7.5v5m0 3.5h.01"/></svg></div>
      <p class="state-title" role="status">${result.error}</p>
      <p class="state-desc">请检查网络连接后重试。</p>
      <button type="button" class="btn-tonal-pill" onclick="${result.retry}">重试</button>
    </div>`;
  }
  return '';
}

function requestResult(page, render, retry, renderResult = render) {
  const result = resultFeedback[page];
  clearTimeout(result.timer);
  result.issue = null;
  // 原型按控制台状态模拟响应，重试用于预览恢复流程。
  const next = !retry && ['empty', 'error'].includes(state.viewState) ? state.viewState : 'normal';
  result.status = 'loading';
  render();
  result.timer = setTimeout(() => { result.status = next; renderResult(); }, 650);
}

function requestLeaderboard(retry = false) {
  // 加载结束只更新曲目和播放按钮，保留正在浏览的标签、指示器及横向滚动位置。
  const renderLoading = retry ? renderLeaderboardTracks : renderLeaderboard;
  requestResult('leaderboard', renderLoading, retry, renderLeaderboardTracks);
}

function openBoardSheet() {
  closePlatformSheet();
  const { boards } = PLATFORM_DISCOVER_CONFIG[state.platformBoard];
  const groups = new Map();
  for (const board of boards) {
    const name = board.group || '综合';
    if (!groups.has(name)) groups.set(name, []);
    groups.get(name).push(board);
  }
  const scrim = document.getElementById('board-scrim');
  const list = document.getElementById('board-groups');
  document.getElementById('board-count').textContent = `${state.platformBoard} · ${boards.length} 个`;
  scrim.querySelector('.icon-btn').innerHTML = ICONS.closeRounded;
  list.innerHTML = [...groups].map(([name, items]) => `
    <section class="board-group">
      <h4>${name}</h4>
      <div class="board-group-grid">
        ${items.map(b => `<button class="board-choice" aria-pressed="${b.id === state.selectedBoard}" onclick="chooseBoard('${b.id}')">${b.name}</button>`).join('')}
      </div>
    </section>`).join('');
  scrim.classList.add('active');
  const active = list.querySelector('[aria-pressed="true"]');
  list.scrollTop = 0;
  const offset = active.getBoundingClientRect().bottom - list.getBoundingClientRect().bottom;
  if (offset > 0) list.scrollTop = offset + 8;
  active.focus({ preventScroll: true });
}

function closeBoardSheet() {
  const scrim = document.getElementById('board-scrim');
  if (!scrim.classList.contains('active')) return;
  scrim.classList.remove('active');
  document.getElementById('board-all')?.focus({ preventScroll: true });
}

function chooseBoard(id) {
  closeBoardSheet();
  if (state.selectedBoard === id) {
    const scroll = document.querySelector('#screen-leaderboard .board-nav .unified-tab-scroll');
    const active = scroll?.querySelector('.unified-tab-item.active');
    scrollTabItemToCenter(scroll, active, true);
    return;
  }
  state.selectedBoard = id;
  document.getElementById('screen-leaderboard').scrollTop = 0;
  requestLeaderboard();
}

function renderLeaderboardTracks() {
  const hasTracks = resultFeedback.leaderboard.status === 'normal';
  document.getElementById('board-play-all').hidden = !hasTracks;
  document.getElementById('board-covers').innerHTML = hasTracks
    ? TRACKS.slice(0, 3).map(track => coverHtml(track.grad, 'board-cover', '', track)).join('')
    : '';
  document.getElementById('board-tracks').innerHTML = hasTracks
    ? cachedErrorHtml('leaderboard') + TRACKS.map((t, i) => trackRowHtml(t, i, false, true)).join('')
    : renderResultFeedback('leaderboard');
}

function renderLeaderboard() {
  const el = document.getElementById('screen-leaderboard');
  const cfg = PLATFORM_DISCOVER_CONFIG[state.platformBoard] || PLATFORM_DISCOVER_CONFIG['网易云音乐'];
  const boards = cfg.boards;
  const restoreFocus = document.activeElement.id === 'board-all';
  const board = boards.find(b => b.id === state.selectedBoard) || boards[0];
  state.selectedBoard = board.id;

  el.innerHTML = `
    <header class="home-head">
      ${homeScene}
    <div class="page-header">
      <h2 class="page-title">排行榜</h2>
      ${searchLaunchButton()}
      <span class="home-ornament" aria-hidden="true"></span>
      ${platformPopupHtml('board', state.platformBoard)}
    </div>
    <div class="board-nav">
      <div class="unified-tab-scroll">
        <div class="unified-tab-track" data-tab-group="boardTab">
          <div class="unified-tab-indicator ${state.tabLoadingGroup === 'boardTab' ? 'loading' : ''}"></div>
          ${boards.map(b => `<button class="unified-tab-item ${b.id === board.id ? 'active' : ''}" onclick="switchUnifiedTab('boardTab', '${b.id}', 'selectedBoard', requestLeaderboard)">${b.name}</button>`).join('')}
        </div>
      </div>
      <button id="board-all" ${boards.length > 4 ? '' : 'hidden'} class="tag-filter-btn" onclick="openBoardSheet()" aria-haspopup="dialog" aria-label="全部榜单，${boards.length} 个">
        <svg aria-hidden="true" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2">
          <rect x="3" y="3" width="7" height="7" rx="2"/><rect x="14" y="3" width="7" height="7" rx="2"/>
          <rect x="3" y="14" width="7" height="7" rx="2"/><rect x="14" y="14" width="7" height="7" rx="2"/>
        </svg><span>全部</span>
      </button>
    </div>
    </header>
    <div class="tab-content-anim">
      <div class="board-summary">
        <div id="board-covers" aria-hidden="true"></div>
        <div class="board-sound" aria-hidden="true">
          <svg viewBox="0 0 190 120" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round">
            <path d="M3 84v4m6-9v14m6-23v32m6-28v23m6-32v42m6-52v58m6-40v24m6-32v37m6-23v12m6-16v18m6-34v41m6-53v57m6-46v41m6-35v23m6-33v50"/>
          </svg>
          <div class="board-disc"><span></span></div>
        </div>
        <h3>${board.name}</h3>
        <small>${board.updated}</small>
        <button id="board-play-all" class="play-all-pill" onclick="playCollection(TRACKS.map(track => track.id))">${ICONS.playRounded(13)} 播放全部</button>
      </div>
      <div id="board-tracks"></div>
    </div>
    <div class="scroll-bottom-spacer"></div>
  `;
  const nav = el.querySelector('.board-nav');
  const scroll = nav.querySelector('.unified-tab-scroll');
  const track = scroll.firstElementChild;
  const all = nav.querySelector('#board-all');
  renderLeaderboardTracks();
  if (restoreFocus) all.focus({ preventScroll: true });
  // 从全部榜单跳转或初始进入时定位选中项居中；点按标签时先恢复原滚动位置再由指示器动画平滑居中。
  const active = track.querySelector('.active');
  if (!state.tabIndicatorPrev.boardTab) {
    scrollTabItemToCenter(scroll, active, false);
  }
  function updateEdge() {
    const hasLeft = scroll.scrollLeft > 1;
    const hasRight = scroll.scrollLeft + scroll.clientWidth < scroll.scrollWidth - 1;
    nav.classList.toggle('has-left', hasLeft);
    nav.classList.toggle('has-right', hasRight);
  }
  scroll.addEventListener('scroll', updateEdge);
  initUnifiedTabIndicators();
  updateEdge();
}

registerGlobals({
  resultFeedback,
  renderResultFeedback,
  requestResult,
  requestLeaderboard,
  openBoardSheet,
  closeBoardSheet,
  chooseBoard,
  renderLeaderboardTracks,
  renderLeaderboard,
});

export {
  resultFeedback,
  renderResultFeedback,
  requestResult,
  requestLeaderboard,
  openBoardSheet,
  closeBoardSheet,
  chooseBoard,
  renderLeaderboardTracks,
  renderLeaderboard,
};
