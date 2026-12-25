import './mine.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

function openLibraryGroup(id) {
  state.selectedFavCategoryId = id;
  state.favTab = 'tracks';
  openFavoritesOverlay(id);
}

const RECENT_LIMIT = 10;
function renderMine() {
  const el = document.getElementById('screen-mine');
  const empty = state.viewState === 'empty';
  const history = empty ? [] : state.historyIds;
  const recent = history.slice(0, RECENT_LIMIT);
  const groups = empty ? [] : state.favoriteCategories;
  const totalUniqueFavs = empty ? 0 : getAllFavoriteTrackEntries().length;
  el.innerHTML = `
    <div class="page-header">
      <h2 class="page-title">我的</h2>
      ${searchLaunchButton()}
      <button class="icon-btn" onclick="openFeedbackDialog()" aria-label="意见反馈" title="意见反馈">${ICONS.feedback}</button>
      <button class="icon-btn" onclick="openSettingsOverlay()" aria-label="设置" title="设置">${ICONS.settings}</button>
    </div>
    <div class="library-shortcuts">
      <button class="library-tile" onclick="openFavoritesOverlay(FAV_ALL_ID)">
        <span class="library-tile-art" aria-hidden="true">
          <svg width="38" height="36" viewBox="0 0 38 36" fill="currentColor">
            <rect x="7" y="3" width="28" height="28" rx="8" opacity=".35" transform="rotate(12 21 17)"/>
            <g transform="rotate(-8 16 19)"><rect x="2" y="5" width="28" height="28" rx="8"/>
              <path fill="var(--color-surface)" d="M16 26s-8-4.7-8-10a4.5 4.5 0 0 1 8-2.5 4.5 4.5 0 0 1 8 2.5c0 5.3-8 10-8 10Z"/>
            </g>
          </svg>${ICONS.chevronRight}
        </span><strong>我的收藏</strong>
        <small>${totalUniqueFavs} 首歌曲 · ${empty ? 0 : state.favoriteSongListIds.length} 个歌单</small>
      </button>
      <button class="library-tile" onclick="openHistoryOverlay()">
        <span class="library-tile-art" aria-hidden="true">
          <svg width="38" height="36" viewBox="0 0 38 36" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round">
            <path d="M3 16v5M35 15v7" opacity=".45"/><path d="M9 10v17M29 8v21" opacity=".7"/>
            <path d="M15 5v27M22 12v13"/>
          </svg>${ICONS.chevronRight}
        </span><strong>试听记录</strong><small>${history.length} 首歌曲</small>
      </button>
    </div>
    <div class="library-heading">
      <h3>收藏分组</h3>
      <button class="text-action-btn" onclick="openCreateFavCategoryDialog()">${ICONS.plusRounded} 新建分组</button>
    </div>
    <div class="library-groups">
      ${groups.map(group => {
        const first = group.trackIds[0];
        return `<button class="library-group" onclick="openLibraryGroup('${group.id}')">
          ${first ? coverHtml(findTrackById(first).grad, 'library-art') : `<div class="library-art empty">${ICONS.heartAction(false)}</div>`}
          <strong>${escapeHtml(group.name)}</strong><small>${group.trackIds.length} 首</small>
        </button>`;
      }).join('')}
    </div>
    ${groups.length ? '' : '<div class="library-empty">新建分组，整理喜欢的歌曲</div>'}
    <div class="library-heading">
      <h3>最近播放</h3>
      ${recent.length ? `<button class="text-action-btn" onclick="playCollection(state.historyIds.slice(0, ${RECENT_LIMIT}))">${ICONS.playRounded(14)} 播放全部</button>` : ''}
    </div>
    ${state.viewState === 'loading' ? renderSkeletonRows(3) : recent.length
      ? recent.map((id, index) => trackRowHtml(findTrackById(id), index, true)).join('')
      : `<div class="recent-empty">
          <svg width="144" height="72" viewBox="0 0 144 72" fill="none" aria-hidden="true">
            <ellipse cx="72" cy="67" rx="32" ry="3" fill="var(--color-on-surface)" opacity=".06"/>
            <g stroke="currentColor" stroke-width="3" stroke-linecap="round" opacity=".32">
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
    ${state.viewState !== 'loading' && history.length > RECENT_LIMIT
      ? `<button class="recent-all" onclick="openHistoryOverlay()" aria-label="查看全部试听记录">查看全部${ICONS.chevronRight}</button>`
      : ''}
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

function renderHistoryOverlay() {
  const el = document.getElementById('overlay-history');
  el.classList.toggle('active', state.showHistoryOverlay);
  if (!state.showHistoryOverlay) return;

  const historyTracks = state.viewState === 'empty'
    ? []
    : state.historyIds.map(id => findTrackById(id)).filter(Boolean);
  const body = state.viewState === 'loading' ? renderSkeletonRows(5)
    : historyTracks.length === 0
      ? `<div class="state-box" role="status">
          <div class="state-icon" aria-hidden="true">
            <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="8.2" fill="currentColor" fill-opacity="0.14"/><path d="M12 8v4.2l2.8 1.8"/></svg>
          </div>
          <p class="state-title">暂无试听记录</p>
          <p class="state-desc">播放过的歌曲会自动记录在这里。</p>
        </div>`
      : historyTracks.map((t, i) => trackRowHtml(t, i, true, false)).join('');

  el.innerHTML = `
    <div class="top-nav-bar">
      <button class="icon-btn" onclick="closeHistoryOverlay()" aria-label="返回我的">${ICONS.backRounded}</button>
      <span style="font-size:16px;font-weight:600;flex:1;">返回我的</span>
      ${historyTracks.length > 0 ? `<button class="text-action-btn" onclick="openClearHistoryDialog()">${ICONS.trashRounded}<span>清空</span></button>` : ''}
    </div>
    <div class="overlay-scroll">
      <div style="display:flex;align-items:center;justify-content:space-between;margin:4px 0 14px;">
        <h2 class="page-title">试听记录</h2>
        ${historyTracks.length > 0 ? `<button class="play-all-pill" onclick="playCollection(state.historyIds)">${ICONS.playRounded(13)} 播放全部</button>` : ''}
      </div>
      ${body}
      <div class="detail-scroll-spacer"></div>
    </div>
  `;
}

function openHistoryOverlay() { state.showHistoryOverlay = true; syncChromeVisibility(); renderHistoryOverlay(); }
function closeHistoryOverlay() { state.showHistoryOverlay = false; syncChromeVisibility(); renderHistoryOverlay(); }
function clearHistory() { state.historyIds = []; renderAll(); }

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
