import './mine.css';
import { homeScene } from '../../components/HomeScene.js';
import { snowfall } from '../../components/Snowfall.js';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

function openLibraryGroup(id) {
  state.selectedFavCategoryId = id;
  state.favTab = 'tracks';
  openFavoritesOverlay(id);
}

const RECENT_LIMIT = 10;
// 只展示当前列表里的真实条目，空列表保留功能图标。
function shortcutArt(tracks) {
  return `<div class="library-tile-art" aria-hidden="true">
    ${tracks.map(t => coverHtml(t.grad, 'library-sleeve', '', t)).join('')}
    <span class="library-symbol">${ICONS.heartAction(true)}</span>
  </div>`;
}

// 封面放在夹背和前袋之间，空库也保留完整的文件夹和音符。
function musicFolderArt(tracks) {
  return `<div class="library-tile-art music-folder" aria-hidden="true">
    <svg viewBox="0 0 60 48" fill="currentColor">
      <path d="M3 12Q3 6 9 6h12q3 0 5 3l2 3h22q6 0 6 6v20q0 7-7 7H10q-7 0-7-7Z"/>
    </svg>
    ${tracks.slice(0, 2).map(t => coverHtml(t.grad, 'folder-cover', '', t)).join('')}
    <svg class="folder-front" viewBox="0 0 60 48" fill="currentColor">
      <path d="M2 23q-.6-5 5-5h14q3 0 5 2l2 2h25q6 0 5 6l-2 12q-1 6-7 6H11q-6 0-7-6Z"/>
      <path class="folder-note" d="M26 27.5 39 25v11c0 4.5-8 5.4-8 1 0-2.3 3-3.8 5-3v-4.6l-7 1.4V38c0 4.5-8 5.4-8 1 0-2.3 3-3.8 5-3Z"/>
    </svg>
  </div>`;
}

function renderMine() {
  const el = document.getElementById('screen-mine');
  const empty = state.viewState === 'empty';
  const history = empty ? [] : state.historyIds;
  const recent = history.slice(0, RECENT_LIMIT);
  const groups = empty ? [] : state.favoriteCategories;
  const favorites = empty ? [] : getAllFavoriteTrackEntries();
  const localTracks = empty ? [] : (globalThis.getVisibleLocalTracks?.() || []);
  const cacheStats = globalThis.getCachedAudioStats?.() || { count: 0, completeMb: 0, disabled: false };
  const cacheStripSub = cacheStats.disabled
    ? '音频缓存已关闭'
    : cacheStats.count > 0
      ? `${cacheStats.count} 首 · ${cacheStats.completeMb} MB`
      : '暂无已缓存歌曲';
  el.innerHTML = `
    <div class="mine-pinned">
    <header class="home-head">
      ${homeScene}
    <div class="page-header">
      <h2 class="page-title">我的</h2>
      ${searchLaunchButton()}
      <span class="home-ornament" aria-hidden="true"></span>
      <button class="icon-btn" onclick="openFeedbackDialog()" aria-label="意见反馈" title="意见反馈">${ICONS.feedback}</button>
      <button class="icon-btn" onclick="openSettingsOverlay()" aria-label="设置" title="设置">${ICONS.settings}</button>
    </div>
    </header>
    ${snowfall}
    </div>
    <div class="mine-content">
    <div class="library-shortcuts">
      <button class="library-tile" onclick="openFavoritesOverlay(FAV_ALL_ID)">
        ${shortcutArt(favorites.slice(0, 2).map(entry => entry.track))}
        <strong>我的收藏${ICONS.chevronRight}</strong>
        <small>${favorites.length} 首 · ${empty ? 0 : state.favoriteSongListIds.length} 个歌单</small>
      </button>
      <button type="button" class="library-tile library-tile-local" onclick="openLocalMusicOverlay()">
        ${musicFolderArt(localTracks.filter(track => !track.missingDemo))}
        <strong>本地音乐${ICONS.chevronRight}</strong>
        <small>${localTracks.length} 首歌曲</small>
      </button>
    </div>
    <button type="button" class="mine-cache-strip" onclick="openCachedAudioOverlay('mine')">
      <span class="mine-cache-strip-icon">${ICONS.storage}</span>
      <strong class="mine-cache-strip-title">已缓存歌曲</strong>
      <span class="mine-cache-strip-sub">${cacheStripSub}</span>
      ${ICONS.chevronRight}
    </button>
    <div class="library-heading">
      <h3>收藏分组${groups.length ? `<small>${groups.length}</small>` : ''}</h3>
      ${groups.length > 3 ? `<button class="text-action-btn library-layout" onclick="openGroupMenu()" aria-label="查看全部收藏分组">全部${ICONS.chevronRight}</button>` : ''}
      <button class="text-action-btn" onclick="openCreateFavCategoryDialog()">${ICONS.plusRounded} 新建分组</button>
    </div>
    <div id="library-groups" class="library-groups">
      ${groups.map(group => {
        const first = group.trackIds.length ? findTrackById(group.trackIds[0]) : null;
        return `<button class="library-group" onclick="openLibraryGroup('${group.id}')">
          <div class="library-jacket">${first ? coverHtml(first.grad, 'library-art', '', first) : `<div class="library-art empty">${ICONS.heartAction(false)}</div>`}
          <small>${group.trackIds.length} 首</small></div>
          <strong>${escapeHtml(group.name)}</strong>
        </button>`;
      }).join('')}
    </div>
    ${groups.length ? '' : '<div class="library-empty">新建分组，整理喜欢的歌曲</div>'}
    <div class="library-heading">
      <h3><button class="recent-link" onclick="openHistoryOverlay()" aria-label="查看全部试听记录">最近播放<small>${history.length}</small>${ICONS.chevronRight}</button></h3>
      ${recent.length ? `<button class="text-action-btn" onclick="playCollection(state.historyIds.slice())">${ICONS.playRounded(14)} 播放全部</button>` : ''}
    </div>
    <div class="recent-panel">
    ${state.viewState === 'loading' ? renderSkeletonRows(3) : recent.length
      ? recent.map((id, index) => trackRowHtml(findTrackById(id), index, true)).join('')
      : `<div class="recent-empty">
          <svg width="144" height="72" viewBox="0 0 144 72" fill="none" aria-hidden="true">
            <ellipse cx="72" cy="67" rx="32" ry="3" fill="var(--color-on-surface)" opacity=".06"/>
            <g class="empty-wave" stroke="currentColor" stroke-width="3" stroke-linecap="round" opacity=".32">
              <path d="M8 34v2m7-7v12m7-19v26m7-21v16m7-11v6M108 32v6m7-11v16m7-21v26m7-19v12m7-7v2"/>
            </g>
            <circle cx="72" cy="34" r="29" fill="var(--color-on-surface)" opacity=".12"/>
            <g stroke="var(--color-on-surface)" opacity=".22" stroke-linecap="round">
              <path d="M47 34a25 25 0 0 1 25-25M97 34a25 25 0 0 1-25 25"/>
              <path d="M51 34a21 21 0 0 1 21-21M93 34a21 21 0 0 1-21 21"/>
            </g>
            <circle cx="72" cy="34" r="14" fill="currentColor"/>
            <circle cx="72" cy="34" r="4" fill="var(--color-surface)"/>
          </svg>
          听过的歌曲会显示在这里
        </div>`}
    </div>
    </div>
    <div class="scroll-bottom-spacer"></div>`;

}

let feedbackLastSentAt = 0;

function openFeedbackDialog() {
  const card = document.getElementById('dialog-card');
  card.innerHTML = `
    <div class="feedback-dialog">
      <h3>意见反馈</h3>
      <p class="feedback-desc">遇到闪退、播放异常或有改进建议，欢迎告诉我们。</p>
      <div class="feedback-field-wrap">
        <textarea id="feedback-message-input" class="search-input" maxlength="500" placeholder="请描述遇到的问题或改进建议（至少 5 个字）" oninput="updateFeedbackCounter()"></textarea>
        <span id="feedback-counter" class="feedback-counter">0 / 500</span>
      </div>
      <input id="feedback-contact-input" class="search-input feedback-contact" maxlength="100" placeholder="联系方式（选填，如邮箱 / QQ / 微信）" />
      <label class="feedback-diag-option">
        <input id="feedback-diag-check" type="checkbox" checked />
        <div>
          <div class="feedback-diag-title">附带脱敏诊断日志</div>
          <div class="feedback-diag-sub">包含应用版本、设备型号、播放状态及脱敏运行轨迹，不含音源脚本与个人隐私。</div>
        </div>
      </label>
      <div id="feedback-error" role="alert"></div>
      <div class="settings-dialog-actions">
        <button class="btn-tonal-pill" onclick="closeDialog()">取消</button>
        <button id="feedback-submit-btn" class="btn-primary-pill" style="height:40px;" onclick="submitFeedbackForm()">提交反馈</button>
      </div>
    </div>
  `;
  document.getElementById('dialog-scrim').classList.add('active');
  document.getElementById('feedback-message-input')?.focus();
}

function updateFeedbackCounter() {
  const input = document.getElementById('feedback-message-input');
  const counter = document.getElementById('feedback-counter');
  const errorEl = document.getElementById('feedback-error');
  if (input && counter) {
    counter.textContent = `${input.value.trim().length} / 500`;
  }
  if (errorEl) errorEl.textContent = '';
}

function submitFeedbackForm() {
  const input = document.getElementById('feedback-message-input');
  const diagCheck = document.getElementById('feedback-diag-check');
  const errorEl = document.getElementById('feedback-error');
  const message = (input?.value || '').trim();
  const now = Date.now();
  const remainingSec = Math.ceil((60000 - (now - feedbackLastSentAt)) / 1000);
  if (feedbackLastSentAt > 0 && remainingSec > 0) {
    if (errorEl) errorEl.textContent = `提交过于频繁，请 ${remainingSec} 秒后再试`;
    return;
  }
  if (message.length < 5) {
    if (errorEl) errorEl.textContent = '反馈内容至少需要 5 个字';
    input?.focus();
    return;
  }
  feedbackLastSentAt = now;
  closeDialog();
  showProtoToast(diagCheck?.checked ? '反馈已提交（已附带脱敏日志），感谢建议' : '反馈已提交，感谢你的建议');
}

let historyQuery = '';

function renderHistoryOverlay() {
  const el = document.getElementById('overlay-history');
  el.classList.toggle('active', state.showHistoryOverlay);
  if (!state.showHistoryOverlay) return;

  const tracks = state.viewState === 'empty' ? [] : state.historyIds.map(id => findTrackById(id)).filter(Boolean);
  const ready = state.viewState !== 'loading' && tracks.length > 0;
  const body = state.viewState === 'loading' ? renderSkeletonRows(5)
    : !ready ? `<div class="state-box" role="status">
          <div class="state-icon" aria-hidden="true">
            <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="8.2" fill="currentColor" fill-opacity="0.14"/><path d="M12 8v4.2l2.8 1.8"/></svg>
          </div>
          <p class="state-title">暂无试听记录</p>
          <p class="state-desc">播放过的歌曲会自动记录在这里。</p>
        </div>`
    : `<div class="history-tools">
        <div class="history-filter">
          ${ICONS.searchRounded(17)}
          <input class="search-input" type="search" aria-label="按歌名、歌手或专辑筛选试听记录" placeholder="歌名、歌手、专辑">
          <button type="button" aria-label="清除筛选" hidden>${ICONS.closeRounded}</button>
        </div>
        <button class="play-all-pill">${ICONS.playRounded(13)} 播放全部</button>
      </div>
      <div class="history-summary" role="status"></div>
      <div class="history-list"></div>`;

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeHistoryOverlay()" aria-label="返回我的">${ICONS.backRounded}</button>
      <h2 class="history-title">试听记录</h2>
      ${ready ? `<button class="text-action-btn" onclick="openClearHistoryDialog()" aria-label="清空全部试听记录">${ICONS.trashRounded}<span>清空</span></button>` : ''}
    </div>
    <div class="overlay-scroll">
      ${body}
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
  if (!ready) return;

  const input = el.querySelector('input');
  const clear = el.querySelector('.history-filter button');
  const play = el.querySelector('.play-all-pill');
  const list = el.querySelector('.history-list');
  const summary = el.querySelector('.history-summary');
  function updateResults() {
    historyQuery = input.value;
    const query = historyQuery.trim().toLowerCase();
    const matches = tracks.filter(track => [track.name, track.artist, track.album]
      .some(value => value?.toLowerCase().includes(query)));
    clear.hidden = !historyQuery;
    play.disabled = !matches.length;
    play.lastChild.textContent = query ? ' 播放结果' : ' 播放全部';
    play.onclick = () => playCollection(matches.map(track => track.id));
    summary.textContent = query ? `找到 ${matches.length} 首 · 共 ${tracks.length} 首` : `最近听过 · ${tracks.length} 首`;
    list.innerHTML = matches.length
      ? matches.map((track, i) => trackRowHtml(track, i, true)).join('')
      : '<p class="history-miss">没有匹配的歌曲，试试其他关键词</p>';
  }
  input.value = historyQuery;
  input.oninput = updateResults;
  clear.onclick = () => { input.value = ''; updateResults(); input.focus(); };
  updateResults();
}

function openHistoryOverlay() { historyQuery = ''; state.showHistoryOverlay = true; syncChromeVisibility(); renderHistoryOverlay(); }
function closeHistoryOverlay() { state.showHistoryOverlay = false; syncChromeVisibility(); renderHistoryOverlay(); }
function clearHistory() { historyQuery = ''; state.historyIds = []; renderAll(); }

function openClearHistoryDialog() {
  showActionDialog('清空试听记录？', '清空后无法恢复，不影响收藏和播放队列。',
    '<button class="btn-primary-pill fav-danger" onclick="clearHistory();closeDialog()">确认清空</button>');
}

registerGlobals({
  openLibraryGroup,
  renderMine,
  openFeedbackDialog,
  updateFeedbackCounter,
  submitFeedbackForm,
  renderHistoryOverlay,
  openHistoryOverlay,
  closeHistoryOverlay,
  clearHistory,
  openClearHistoryDialog,
});

export {
  openLibraryGroup,
  renderMine,
  openFeedbackDialog,
  updateFeedbackCounter,
  submitFeedbackForm,
  renderHistoryOverlay,
  openHistoryOverlay,
  closeHistoryOverlay,
  clearHistory,
  openClearHistoryDialog,
};
