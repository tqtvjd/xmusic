import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { escapeHtml } from '../core/utils.js';

/**
 * 吸顶轻量圆角胶囊搜索栏（对应 Compose XMusicInlineSearchBar）
 *
 * @param {Object} options
 * @param {string} [options.id=''] 输入框 DOM id
 * @param {string} [options.value=''] 当前搜索词
 * @param {string} [options.placeholder='搜索歌名、歌手或专辑...'] 占位提示
 * @param {string} [options.oninput=''] 输入事件表达式
 * @param {string} [options.onclear=''] 清空按钮点击事件表达式
 * @param {string} [options.extraClass=''] 追加容器样式类名
 * @param {string} [options.ariaLabel=''] 无障碍标签
 */
function inlineSearchBarHtml({
  id = '',
  value = '',
  placeholder = '搜索歌名、歌手或专辑...',
  oninput = '',
  onclear = '',
  extraClass = '',
  ariaLabel = '',
} = {}) {
  const cls = ['inline-filter-bar', extraClass].filter(Boolean).join(' ');
  const idAttr = id ? ` id="${escapeHtml(id)}"` : '';
  const ariaAttr = ariaLabel ? ` aria-label="${escapeHtml(ariaLabel)}"` : '';
  const oninputAttr = oninput ? ` oninput="${oninput}"` : '';
  const onclearAttr = onclear ? ` onclick="${onclear}"` : '';
  const hasValue = Boolean(value);
  return `
    <div class="${cls}">
      ${ICONS.searchRounded(16, 'var(--color-on-surface-variant)')}
      <input${idAttr} type="text" value="${escapeHtml(value)}" placeholder="${escapeHtml(placeholder)}"${ariaAttr}${oninputAttr} />
      <button type="button" ${hasValue ? '' : 'hidden'} class="icon-btn"${onclearAttr} aria-label="清空搜索">${ICONS.closeRounded}</button>
    </div>
  `;
}

registerGlobals({
  inlineSearchBarHtml,
});

export {
  inlineSearchBarHtml,
};
