import './DetailTopBar.css';
import { ICONS } from './icons.js';
import { registerGlobals } from '../core/registry.js';
import { escapeHtml } from '../core/utils.js';

const searchActions = {
  detail: { label: '搜索歌单中的歌曲', toggle: 'toggleDetailSearch', input: 'handleDetailSearchInput' },
  artist: { label: '搜索这位歌手的热门歌曲', toggle: 'setArtistSearchOpen', input: 'onArtistSearchInput' },
  album: { label: '搜索专辑中的歌曲', toggle: 'setAlbumSearchOpen', input: 'onAlbumSearchInput' },
};

export function detailSearchSlotHtml({ type, title, searchable = true, open, query }) {
  const { label, toggle, input } = searchActions[type];
  return `
    <div class="detail-search-slot">
      <span class="detail-nav-title">${escapeHtml(title)}</span>
      <div id="${type}-search-pill" class="detail-search-pill" ${searchable ? '' : 'hidden'}>
        <button id="${type}-search-btn" type="button" class="detail-search-trigger"
          onclick="${toggle}(this.getAttribute('aria-expanded') !== 'true')"
          aria-label="${label}" aria-expanded="${open}" title="${label}">${ICONS.searchRounded(18)}</button>
        <input id="${type}-filter-input" class="detail-search-input" type="text" value="${escapeHtml(query)}"
          placeholder="${label}" aria-label="${label}"
          oninput="this.closest('.detail-top-bar').classList.toggle('has-filter', Boolean(this.value.trim())); ${input}(this.value)"
          onkeydown="if(event.key==='Escape' && !event.isComposing){event.preventDefault(); ${toggle}(false)}" />
        <button type="button" class="detail-search-clear" onclick="clearDetailSearch(this)" aria-label="清空或收起搜索">${ICONS.closeRounded}</button>
      </div>
    </div>
  `;
}

// 保留胶囊节点，让宽度过渡可中途反向，列表滚动位置不受开合影响。
export function syncDetailSearch(type, open, { focus = true, auto = false, clearQuery = false } = {}) {
  const bar = document.getElementById(type + '-top-bar');
  if (!bar) return;
  const input = bar.querySelector('.detail-search-input');
  const trigger = bar.querySelector('.detail-search-trigger');
  if (clearQuery) input.value = '';
  bar.classList.toggle('search-open', open);
  bar.classList.toggle('has-filter', Boolean(input.value.trim()));
  trigger.setAttribute('aria-expanded', String(open));
  if (open && focus) input.focus({ preventScroll: true });
  if (!open && !auto) trigger.focus({ preventScroll: true });
}

function clearDetailSearch(button) {
  const pill = button.closest('.detail-search-pill');
  const input = pill.querySelector('input');
  if (!input.value) return pill.querySelector('.detail-search-trigger').click();
  input.value = '';
  input.dispatchEvent(new Event('input'));
  input.focus({ preventScroll: true });
}

registerGlobals({ clearDetailSearch });

export function detailTopBarHtml(options) {
  const { type, open, query } = options;
  return `
    <div id="${type}-top-bar" class="detail-top-bar ${open ? 'search-open' : ''} ${query.trim() ? 'has-filter' : ''}">
      <button type="button" class="icon-btn" onclick="closeArtistOrAlbumDetail()" aria-label="返回">${ICONS.backRounded}</button>
      ${detailSearchSlotHtml(options)}
    </div>
  `;
}
