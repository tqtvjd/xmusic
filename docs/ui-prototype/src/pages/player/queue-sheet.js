import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';

function queueTrackListHtml() {
  if (state.viewState === 'empty' || state.queue.length === 0) {
    return `<div class="state-box compact" role="status">
      <div class="state-icon" aria-hidden="true">${lineIcon('M4 6h16M4 12h9M4 18h7M16 13l5 3-5 3z', 26)}</div>
      <p class="state-title">播放队列为空</p>
      <p class="state-desc">在歌曲的更多菜单中选择「加入播放队列末尾」。</p>
    </div>`;
  }
  const query = state.queueSearchOpen ? state.queueSearchQuery.trim().toLowerCase() : '';
  const entries = state.queue
    .map((t, idx) => ({ t, idx }))
    .filter(({ t }) => !query || t.name.toLowerCase().includes(query) || t.artist.toLowerCase().includes(query) || (t.album || '').toLowerCase().includes(query));
  if (entries.length === 0) {
    return filterEmptyHtml('队列中未找到匹配歌曲');
  }
  return entries.map(({ t, idx }) => {
    const isCurr = t.id === state.currentTrackId;
    return `
      <div class="track-row ${isCurr ? 'playing' : ''}" onclick="playTrack('${t.id}');closeQueueSheet()">
        <div class="track-index">${isCurr ? `<span class="queue-wave ${state.isPlaying ? 'playing' : ''}" aria-label="当前曲目"><i></i><i></i><i></i><i></i></span>` : idx + 1}</div>
        <div class="track-meta">
          <div class="track-title">${maybeLong(t.name)}</div>
          <div class="track-sub">${t.artist}</div>
        </div>
        <button class="icon-btn" onclick="event.stopPropagation(); removeFromQueue('${t.id}')" aria-label="移出队列">
          ${ICONS.closeRounded}
        </button>
      </div>
    `;
  }).join('');
}

function updateQueueTrackList() {
  const box = document.getElementById('queue-track-list');
  if (box) box.innerHTML = queueTrackListHtml();
}

function toggleQueueSearch() {
  state.queueSearchOpen = !state.queueSearchOpen;
  if (!state.queueSearchOpen) state.queueSearchQuery = '';
  renderQueueSheet();
  if (state.queueSearchOpen) document.getElementById('queue-filter-input')?.focus();
}

function requestQueueClear() {
  showActionDialog('清空播放队列？', `将移出队列中的全部 ${state.queue.length} 首歌曲，不影响收藏和试听记录。`,
    '<button class="btn-primary-pill fav-danger" onclick="confirmQueueClear()">确认清空</button>');
}

function confirmQueueClear() {
  state.queue = [];
  state.queueSearchOpen = false;
  state.queueSearchQuery = '';
  closeDialog();
  renderQueueSheet();
}

function renderQueueSheet() {
  const el = document.getElementById('queue-sheet');
  const count = state.viewState === 'empty' ? 0 : state.queue.length;

  el.innerHTML = `
    <div class="sheet-handle"></div>
    <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;margin-bottom:10px;">
      <span class="queue-title">播放队列 <small>${count} 首</small></span>
      ${count > 0 ? `<button class="icon-btn" onclick="toggleQueueSearch()" aria-label="队列内搜索">${ICONS.searchRounded(20)}</button>
        <button class="text-action-btn queue-clear" onclick="requestQueueClear()">${ICONS.trashRounded}清空</button>` : ''}
    </div>
    ${count && state.queueSearchOpen ? `
      <div class="inline-filter-bar">
        ${ICONS.searchRounded(16, 'var(--color-on-surface-variant)')}
        <input id="queue-filter-input" type="text" value="${escapeHtml(state.queueSearchQuery)}" placeholder="搜索队列内的歌名或歌手..." oninput="this.nextElementSibling.hidden=!this.value;state.queueSearchQuery=this.value;updateQueueTrackList()" />
        <button ${state.queueSearchQuery ? '' : 'hidden'} class="icon-btn" onclick="state.queueSearchQuery='';renderQueueSheet();document.getElementById('queue-filter-input')?.focus()" aria-label="清空搜索">${ICONS.closeRounded}</button>
      </div>
    ` : ''}
    <div id="queue-track-list" class="sheet-scroll">${queueTrackListHtml()}</div>
  `;
}

function openQueueSheet() {
  renderQueueSheet();
  document.getElementById('queue-scrim').classList.add('active');
}

function closeQueueSheet() {
  state.queueSearchOpen = false;
  state.queueSearchQuery = '';
  document.getElementById('queue-scrim').classList.remove('active');
}

function playNextInQueue(id) {
  const t = findTrackById(id);
  if (!t) return;
  if (state.queue.length === 0) {
    state.queue.push(t);
  } else {
    const currIdx = state.queue.findIndex(q => q.id === state.currentTrackId);
    const existingIdx = state.queue.findIndex(q => q.id === id);
    if (existingIdx === currIdx) {
      showProtoToast('当前正在播放该曲目');
      return;
    }
    if (existingIdx >= 0) {
      state.queue.splice(existingIdx, 1);
    }
    const updatedCurrIdx = state.queue.findIndex(q => q.id === state.currentTrackId);
    const insertAt = updatedCurrIdx >= 0 ? updatedCurrIdx + 1 : 0;
    state.queue.splice(insertAt, 0, t);
  }
  renderQueueSheet();
  showProtoToast(`已将「${t.name}」设为下一首播放`);
}

function addToQueue(id) {
  const t = findTrackById(id);
  if (t && !state.queue.some(q => q.id === id)) state.queue.push(t);
  renderQueueSheet();
  if (t) showProtoToast(`已加入播放队列末尾`);
}

function removeFromQueue(id) {
  state.queue = state.queue.filter(q => q.id !== id);
  renderQueueSheet();
}

registerGlobals({
  queueTrackListHtml,
  updateQueueTrackList,
  toggleQueueSearch,
  requestQueueClear,
  confirmQueueClear,
  renderQueueSheet,
  openQueueSheet,
  closeQueueSheet,
  playNextInQueue,
  addToQueue,
  removeFromQueue,
});

export {
  queueTrackListHtml,
  updateQueueTrackList,
  toggleQueueSearch,
  requestQueueClear,
  confirmQueueClear,
  renderQueueSheet,
  openQueueSheet,
  closeQueueSheet,
  playNextInQueue,
  addToQueue,
  removeFromQueue,
};
