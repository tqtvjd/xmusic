import './Gallery.css';
import { registerGlobals } from '../core/registry.js';
import { ICONS } from './icons.js';
import { state } from '../state/store.js';
import { escapeHtml } from '../core/utils.js';
import { playAllButtonHtml } from './PlayAllButton.js';
import { inlineSearchBarHtml } from './InlineSearchBar.js';
import { coverHtml, trackRowHtml, renderSkeletonRows } from './TrackRow.js';
import { showProtoToast } from './Toast.js';
import { openAnchoredMenu } from './AnchoredMenu.js';

const galleryState = {
  open: false,
  activeCategory: 'all', // all | base | nav | list | feedback
  emptyQuery: '',
  filledQuery: '周杰伦',
  selectedChip: '流行',
  demoTabIndex: 0,
  demoSegTab: 'song',
  demoPlatform: '小云音乐',
  demoPlatformOpen: false,
  demoSwitchOn: true,
  demoSwitchOff: false,
  demoQuality: 'flac',
};

const GALLERY_CATEGORIES = [
  { id: 'all', label: '全部' },
  { id: 'base', label: '基础与按钮' },
  { id: 'nav', label: 'Tab 与导航' },
  { id: 'list', label: '列表与表单' },
  { id: 'feedback', label: '状态与弹层' },
];

const GALLERY_TOKENS = [
  { name: 'primary', cssVar: '--color-primary', desc: '主强调色' },
  { name: 'primary-container', cssVar: '--color-primary-container', desc: '主色容器' },
  { name: 'surface', cssVar: '--color-surface', desc: '卡片表面' },
  { name: 'surface-container', cssVar: '--color-surface-container', desc: '次级容器' },
  { name: 'outline', cssVar: '--color-outline-variant', desc: '分割描边' },
];

const GALLERY_DEMO_TRACKS = {
  normal: {
    id: 't1',
    name: '晴天 (Live)',
    artist: '周杰伦',
    album: '叶惠美',
    quality: 'SQ',
    grad: 0,
  },
  cover: {
    id: 't2',
    name: '富士山下',
    artist: '陈奕迅',
    album: 'What\'s Going On...?',
    quality: 'HR',
    grad: 2,
  },
  tagged: {
    id: 't3',
    name: '稻香',
    artist: '周杰伦',
    album: '魔杰座',
    quality: 'HQ',
    grad: 4,
  },
  longText: {
    id: 't4',
    name: '这是一首用于验证单行省略号截断与右侧更多菜单零挤压的超长测试歌曲名称（2026 典藏母带重制版）',
    artist: '超级无敌长歌手组合名称 feat. 特别出演嘉宾',
    album: '超长专辑副标题自适应截断对比验证合集 Vol.1',
    quality: 'SQ',
    grad: 5,
  },
};

function getPlayingDemoTrack() {
  return {
    id: state.currentTrackId || 't1',
    name: '夜曲（正在播放高亮态）',
    artist: '周杰伦',
    album: '十一月的萧邦',
    quality: 'SQ',
    grad: 1,
  };
}

/**
 * 打开组件画廊覆盖层
 */
function openGalleryOverlay() {
  galleryState.open = true;
  renderGalleryOverlay();
  document.getElementById('overlay-gallery')?.classList.add('active');
  globalThis.syncChromeVisibility?.();
}

/**
 * 关闭组件画廊覆盖层
 */
function closeGalleryOverlay() {
  galleryState.open = false;
  galleryState.demoPlatformOpen = false;
  closeGalleryDemoSheet();
  globalThis.closeDialog?.();
  globalThis.closeTagSheet?.();
  globalThis.closeTrackMoreSheet?.();
  document.getElementById('overlay-gallery')?.classList.remove('active');
  globalThis.syncChromeVisibility?.();
}

/**
 * 切换画廊顶部分类 Tab
 */
function setGalleryCategory(cat) {
  galleryState.activeCategory = cat;
  renderGalleryOverlay();
  const scroller = document.querySelector('#overlay-gallery .gallery-scroll');
  if (scroller) scroller.scrollTop = 0;
}

/**
 * 画廊内快捷切换亮色 / 深色 / AMOLED 主题
 */
function setGalleryTheme(mode) {
  if (typeof setTheme === 'function') {
    setTheme(mode);
  } else {
    state.themeMode = mode;
    document.documentElement.setAttribute('data-theme', mode);
  }
  if (galleryState.open) {
    renderGalleryOverlay();
  }
}

/**
 * 画廊内联搜索栏输入同步
 */
function onGallerySearchInput(slot, value, inputEl) {
  if (slot === 'empty') {
    galleryState.emptyQuery = value;
  } else {
    galleryState.filledQuery = value;
  }
  const clearBtn = inputEl?.nextElementSibling;
  if (clearBtn) clearBtn.hidden = !String(value || '').trim();
}

/**
 * 画廊内联搜索栏清空
 */
function clearGallerySearch(slot, inputId) {
  if (slot === 'empty') {
    galleryState.emptyQuery = '';
  } else {
    galleryState.filledQuery = '';
  }
  const input = document.getElementById(inputId);
  if (input) {
    input.value = '';
    const clearBtn = input.nextElementSibling;
    if (clearBtn) clearBtn.hidden = true;
    input.focus();
  }
  showProtoToast('已清空搜索关键词');
}

/**
 * 画廊芯片选中态演示切换
 */
function toggleGalleryDemoChip(label) {
  galleryState.selectedChip = label;
  renderGalleryOverlay();
}

/**
 * 画廊滑动 Tab 演示切换（局部更新指示器，避免整页重绘闪烁）
 */
function setGalleryDemoTab(index) {
  galleryState.demoTabIndex = index;
  const track = document.getElementById('gallery-unified-tab-track');
  if (!track) {
    renderGalleryOverlay();
    return;
  }
  track.querySelectorAll('.unified-tab-item').forEach((btn, idx) => {
    btn.classList.toggle('active', idx === index);
  });
  syncGalleryTabIndicator(true);
}

/**
 * 画廊分段胶囊演示切换
 */
function setGalleryDemoSeg(seg) {
  galleryState.demoSegTab = seg;
  renderGalleryOverlay();
}

/**
 * 同步画廊滑动 Tab 指示器位置
 */
function syncGalleryTabIndicator(animate = false) {
  const track = document.getElementById('gallery-unified-tab-track');
  if (!track) return;
  const indicator = track.querySelector('.unified-tab-indicator');
  const active = track.querySelector('.unified-tab-item.active');
  if (!indicator || !active) return;
  if (!animate) {
    indicator.style.transition = 'none';
  }
  indicator.style.width = `${active.offsetWidth}px`;
  indicator.style.transform = `translateX(${active.offsetLeft}px)`;
  if (!animate) {
    void indicator.offsetWidth;
    indicator.style.transition = '';
  }
}

/**
 * 切换画廊平台选择器浮层
 */
function toggleGalleryPlatformMenu() {
  galleryState.demoPlatformOpen = !galleryState.demoPlatformOpen;
  renderGalleryOverlay();
}

/**
 * 选择画廊演示平台
 */
function selectGalleryPlatform(name) {
  galleryState.demoPlatform = name;
  galleryState.demoPlatformOpen = false;
  renderGalleryOverlay();
  showProtoToast(`已切换平台：${name}`);
}

/**
 * 切换画廊 M3 Switch 开关
 */
function toggleGallerySwitch(key) {
  galleryState[key] = !galleryState[key];
  renderGalleryOverlay();
}

/**
 * 单选画廊音质卡片
 */
function selectGalleryQuality(key) {
  galleryState.demoQuality = key;
  renderGalleryOverlay();
}

/**
 * 画廊内一键触发标准 Dialog 预览
 */
function openGalleryDemoDialog() {
  const card = document.getElementById('dialog-card');
  const scrim = document.getElementById('dialog-scrim');
  if (!card || !scrim) return;
  card.innerHTML = `
    <h3 style="margin:0 0 8px;font-size:18px;font-weight:700;color:var(--color-on-surface);">组件画廊 · 标准弹窗预览</h3>
    <p style="margin:0 0 18px;font-size:13.5px;line-height:1.55;color:var(--color-on-surface-variant);">
      复用全站 <code>#dialog-scrim</code> 与 <code>.dialog-card</code> 容器，遵循 Material 3 圆角与双按钮动作布局。
    </p>
    <div style="display:flex;justify-content:flex-end;gap:8px;">
      <button type="button" class="btn-tonal-pill" onclick="closeDialog()">取消</button>
      <button type="button" class="btn-primary-pill" onclick="closeDialog();showProtoToast('已确认弹窗操作')">确认</button>
    </div>
  `;
  scrim.classList.add('active');
}

/**
 * 画廊内一键触发 AnchoredMenu 预览
 */
function openGalleryDemoMenu(anchorEl) {
  openAnchoredMenu(anchorEl, '画廊锚定菜单示例', `
    <div class="track-more-list">
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();showProtoToast('触发：下一首播放')">
        ${ICONS.playNext}
        <span>下一首播放</span>
      </button>
      <button class="track-more-item" role="menuitem" onclick="closeTrackMoreSheet();showProtoToast('触发：加入播放队列末尾')">
        ${ICONS.queueTail}
        <span>加入播放队列末尾</span>
      </button>
      <button class="track-more-item active-accent" role="menuitem" onclick="closeTrackMoreSheet();showProtoToast('触发：收藏到分组')">
        ${ICONS.heartAction(true)}
        <span>收藏到分组 (2)</span>
      </button>
    </div>
  `);
}

/**
 * 画廊内一键触发底部抽屉（BottomSheet）预览（作用域隔离在 #overlay-gallery 内）
 */
function openGalleryDemoSheet() {
  const scrim = document.getElementById('gallery-sheet-scrim');
  if (scrim) scrim.classList.add('active');
}

function closeGalleryDemoSheet() {
  const scrim = document.getElementById('gallery-sheet-scrim');
  if (scrim) scrim.classList.remove('active');
}

function showCat(cat) {
  return galleryState.activeCategory === 'all' || galleryState.activeCategory === cat;
}

/**
 * 渲染组件画廊完整视图
 */
function renderGalleryOverlay() {
  const container = document.getElementById('overlay-gallery');
  if (!container) return;

  const currentTheme = document.documentElement.getAttribute('data-theme') || state.themeMode || 'light';
  const chips = ['默认', '流行', '华语', '轻音乐', 'ACG'];
  const tabLabels = ['最热', '最新', '飙升榜', '新歌榜'];
  const platforms = ['小云音乐', '小企音乐', '小枸音乐', '小咪音乐'];
  const qualityList = [
    { key: '128k', name: '标准 128k', sub: '省流流畅播放' },
    { key: '320k', name: '高品 320k', sub: '日常均衡首选' },
    { key: 'flac', name: '无损 FLAC', sub: 'CD 级母带解析' },
    { key: 'hires', name: 'Hi-Res', sub: '高解析度音频' },
  ];

  container.innerHTML = `
    <header class="top-nav-bar gallery-topbar">
      <button type="button" class="icon-btn" onclick="closeGalleryOverlay()" aria-label="返回" title="返回">
        ${ICONS.backRounded}
      </button>
      <div class="gallery-heading">
        <h2 class="gallery-title">组件画廊</h2>
        <div class="gallery-sub">Design System 公共组件与状态矩阵</div>
      </div>
      <div class="gallery-theme-switcher" role="group" aria-label="快捷切换主题">
        <button type="button" class="gallery-theme-btn ${currentTheme === 'light' ? 'active' : ''}" onclick="setGalleryTheme('light')">浅色</button>
        <button type="button" class="gallery-theme-btn ${currentTheme === 'dark' ? 'active' : ''}" onclick="setGalleryTheme('dark')">深色</button>
        <button type="button" class="gallery-theme-btn ${currentTheme === 'amoled' ? 'active' : ''}" onclick="setGalleryTheme('amoled')">纯黑</button>
      </div>
    </header>

    <nav class="gallery-cat-bar" role="tablist" aria-label="组件分类筛选">
      ${GALLERY_CATEGORIES.map(c => `
        <button type="button" role="tab" aria-selected="${galleryState.activeCategory === c.id}"
          class="gallery-cat-btn ${galleryState.activeCategory === c.id ? 'active' : ''}"
          onclick="setGalleryCategory('${c.id}')">${c.label}</button>
      `).join('')}
    </nav>

    <div class="overlay-scroll gallery-scroll">
      ${showCat('base') ? `
        <!-- 1. 主题色板 Token 预览 -->
        <section class="gallery-section" data-cat="base">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">主题色板 Token</h3>
            <span class="gallery-compose-tag">tokens.css</span>
          </div>
          <div class="gallery-token-grid">
            ${GALLERY_TOKENS.map(t => `
              <div class="gallery-token-card">
                <div class="gallery-token-swatch" style="background:var(${t.cssVar});"></div>
                <div class="gallery-token-meta">
                  <div class="gallery-token-name">${escapeHtml(t.name)}</div>
                  <div class="gallery-token-var">${escapeHtml(t.desc)}</div>
                </div>
              </div>
            `).join('')}
          </div>
        </section>

        <!-- 2. 播放全部按钮 -->
        <section class="gallery-section" data-cat="base">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">播放全部按钮</h3>
            <span class="gallery-compose-tag">XMusicPlayAllButton</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">常规 / 带副标题数量</div>
              <div class="gallery-row-wrap">
                ${playAllButtonHtml({ label: '播放全部', onclick: "showProtoToast('触发：播放全部')" })}
                ${playAllButtonHtml({ label: '播放全部', countText: '36 首', onclick: "showProtoToast('触发：播放全部 36 首')" })}
              </div>
            </div>
            <div>
              <div class="gallery-case-label">禁用态 / 紧凑态</div>
              <div class="gallery-row-wrap">
                ${playAllButtonHtml({ label: '播放全部', disabled: true })}
                ${playAllButtonHtml({ label: '播放匹配', countText: '5', extraClass: 'gallery-play-all-compact', onclick: "showProtoToast('触发：紧凑版播放匹配')" })}
              </div>
            </div>
          </div>
        </section>

        <!-- 3. 通用按钮体系与分类漏斗 -->
        <section class="gallery-section" data-cat="base">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">通用按钮与分类漏斗</h3>
            <span class="gallery-compose-tag">Buttons &amp; Filter</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">主色 / 色调 / 文字动作 / 图标按钮</div>
              <div class="gallery-row-wrap">
                <button type="button" class="btn-primary-pill" onclick="showProtoToast('主色胶囊按钮')">主色按钮</button>
                <button type="button" class="btn-tonal-pill" onclick="showProtoToast('色调胶囊按钮')">色调按钮</button>
                <button type="button" class="text-action-btn" onclick="showProtoToast('文字动作按钮')">${ICONS.plusRounded} 新建</button>
                <button type="button" class="icon-btn" aria-label="图标按钮" onclick="showProtoToast('图标按钮')">${ICONS.searchRounded(19)}</button>
                <button type="button" class="icon-btn" aria-label="收藏图标" onclick="showProtoToast('收藏图标')">${ICONS.heartAction(true)}</button>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">分类漏斗（常规 / 带点激活 / 名称+清除拆分态）</div>
              <div class="gallery-row-wrap">
                <button type="button" class="gallery-tag-pill" onclick="showProtoToast('分类漏斗：默认')">${ICONS.filterFunnel(14)} 分类</button>
                <button type="button" class="gallery-tag-pill active" aria-label="分类筛选（已激活）" onclick="showProtoToast('分类漏斗：已筛选')">
                  ${ICONS.filterFunnel(14)}
                  <span class="gallery-tag-dot" aria-hidden="true"></span>
                </button>
                <div class="gallery-tag-split">
                  <button type="button" class="gallery-tag-split-name" onclick="showProtoToast('点击更换分类')">经典老歌</button>
                  <button type="button" class="gallery-tag-split-clear" aria-label="清除分类" onclick="showProtoToast('清除分类筛选')">×</button>
                </div>
              </div>
            </div>
          </div>
        </section>

        <!-- 4. 封面图规格 -->
        <section class="gallery-section" data-cat="base">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">封面图规格</h3>
            <span class="gallery-compose-tag">XMusicCoverImage</span>
          </div>
          <div class="gallery-cover-row">
            <div class="gallery-cover-item">
              ${coverHtml(0, 'track-cover')}
              <span>48px 曲目</span>
            </div>
            <div class="gallery-cover-item">
              ${coverHtml(2, 'playlist-cover gallery-playlist-cover')}
              <span>72px 歌单</span>
            </div>
            <div class="gallery-cover-item">
              ${coverHtml(4, 'gallery-vinyl-cover')}
              <span>44px 迷你黑胶</span>
            </div>
          </div>
        </section>
      ` : ''}

      ${showCat('nav') ? `
        <!-- 5. Tab 分类与分段胶囊 -->
        <section class="gallery-section" data-cat="nav">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">Tab 分类与分段胶囊</h3>
            <span class="gallery-compose-tag">XMusicSegmentedTabBar</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">滑动胶囊指示器 Tab（点击切换）</div>
              <div class="unified-tab-scroll">
                <div id="gallery-unified-tab-track" class="unified-tab-track">
                  <div class="unified-tab-indicator"></div>
                  ${tabLabels.map((label, idx) => `
                    <button type="button" class="unified-tab-item ${galleryState.demoTabIndex === idx ? 'active' : ''}"
                      onclick="setGalleryDemoTab(${idx})">${label}</button>
                  `).join('')}
                </div>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">顶栏分段胶囊（歌曲 | 歌单）</div>
              <div class="gallery-segmented" role="tablist" aria-label="画廊分段胶囊示例">
                <button type="button" role="tab" aria-selected="${galleryState.demoSegTab === 'song'}"
                  class="gallery-seg-btn ${galleryState.demoSegTab === 'song' ? 'active' : ''}"
                  onclick="setGalleryDemoSeg('song')">歌曲 20</button>
                <button type="button" role="tab" aria-selected="${galleryState.demoSegTab === 'playlist'}"
                  class="gallery-seg-btn ${galleryState.demoSegTab === 'playlist' ? 'active' : ''}"
                  onclick="setGalleryDemoSeg('playlist')">歌单 3</button>
              </div>
            </div>
          </div>
        </section>

        <!-- 6. 平台选择器与尖角浮层 -->
        <section class="gallery-section" data-cat="nav">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">平台选择器与尖角浮层</h3>
            <span class="gallery-compose-tag">XMusicPlatformSelector</span>
          </div>
          <div class="gallery-platform-demo">
            ${galleryState.demoPlatformOpen ? '<div class="gallery-platform-backdrop" onclick="toggleGalleryPlatformMenu()"></div>' : ''}
            <button type="button" class="platform-trigger" aria-expanded="${galleryState.demoPlatformOpen}"
              onclick="toggleGalleryPlatformMenu()">
              <span>${escapeHtml(galleryState.demoPlatform)}</span>
              ${ICONS.chevronDown}
            </button>
            ${galleryState.demoPlatformOpen ? `
              <div class="gallery-platform-popup" role="menu" aria-label="切换示例平台">
                <div class="gallery-platform-grid">
                  ${platforms.map(p => `
                    <button type="button" class="gallery-platform-opt ${galleryState.demoPlatform === p ? 'active' : ''}"
                      onclick="selectGalleryPlatform('${p}')">${p}</button>
                  `).join('')}
                </div>
              </div>
            ` : ''}
          </div>
        </section>

        <!-- 7. 吸顶胶囊搜索栏 -->
        <section class="gallery-section" data-cat="nav">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">吸顶胶囊搜索栏</h3>
            <span class="gallery-compose-tag">XMusicInlineSearchBar</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">空态（可输入体验清空按钮显隐）</div>
              ${inlineSearchBarHtml({
                id: 'gallery-search-empty',
                value: galleryState.emptyQuery,
                placeholder: '搜索歌单内的歌名、歌手或专辑...',
                oninput: "onGallerySearchInput('empty', this.value, this)",
                onclear: "clearGallerySearch('empty', 'gallery-search-empty')",
                ariaLabel: '画廊空态搜索栏示例',
              })}
            </div>
            <div>
              <div class="gallery-case-label">有搜索词带清空按钮</div>
              ${inlineSearchBarHtml({
                id: 'gallery-search-filled',
                value: galleryState.filledQuery,
                placeholder: '搜索收藏内的歌名或歌手...',
                oninput: "onGallerySearchInput('filled', this.value, this)",
                onclear: "clearGallerySearch('filled', 'gallery-search-filled')",
                ariaLabel: '画廊有值搜索栏示例',
              })}
            </div>
          </div>
        </section>

        <!-- 8. 状态徽章与筛选芯片 -->
        <section class="gallery-section" data-cat="nav">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">状态徽章与胶囊芯片</h3>
            <span class="gallery-compose-tag">Badge &amp; Chip</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">音质徽章与状态胶囊</div>
              <div class="gallery-row-wrap">
                <span class="quality-badge">HR</span>
                <span class="quality-badge">SQ</span>
                <span class="quality-badge neutral">HQ</span>
                <span class="status-pill">已启用</span>
                <span class="status-pill">无损优先</span>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">筛选芯片（点击切换选中态）</div>
              <div class="chip-row">
                ${chips.map(c => `<button type="button" class="chip ${galleryState.selectedChip === c ? 'selected' : ''}" onclick="toggleGalleryDemoChip('${c}')">${c}</button>`).join('')}
              </div>
            </div>
          </div>
        </section>
      ` : ''}

      ${showCat('list') ? `
        <!-- 9. 标准曲目行 -->
        <section class="gallery-section" data-cat="list">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">标准曲目行</h3>
            <span class="gallery-compose-tag">XMusicTrackRow</span>
          </div>
          <div class="gallery-track-list">
            <div class="gallery-case-label">常规序号行（Top 3 高亮）</div>
            ${trackRowHtml(GALLERY_DEMO_TRACKS.normal, 0, false, true)}
            <div class="gallery-divider"></div>
            <div class="gallery-case-label">封面模式常规行</div>
            ${trackRowHtml(GALLERY_DEMO_TRACKS.cover, 1, true, false)}
            <div class="gallery-divider"></div>
            <div class="gallery-case-label">当前播放高亮行</div>
            ${trackRowHtml(getPlayingDemoTrack(), 2, false, false)}
            <div class="gallery-divider"></div>
            <div class="gallery-case-label">带分组轻标 extraTag</div>
            ${trackRowHtml(GALLERY_DEMO_TRACKS.tagged, 3, true, false, '深夜循环')}
            <div class="gallery-divider"></div>
            <div class="gallery-case-label">超长歌名与歌手截断测试</div>
            ${trackRowHtml(GALLERY_DEMO_TRACKS.longText, 4, true, false, '长分组名测试')}
          </div>
        </section>

        <!-- 10. 表单与设置行控件 -->
        <section class="gallery-section" data-cat="list">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">表单与设置行控件</h3>
            <span class="gallery-compose-tag">Switch &amp; QualityCard</span>
          </div>
          <div class="gallery-stack">
            <div class="gallery-settings-card">
              <div class="gallery-settings-row">
                <div class="gallery-settings-icon">${ICONS.audioEffects}</div>
                <div style="flex:1;min-width:0;">
                  <div class="track-title">开关行（开启态）</div>
                  <div class="track-sub">点击右侧 M3 Switch 切换</div>
                </div>
                <button type="button" class="m3-switch ${galleryState.demoSwitchOn ? 'on' : ''}" role="switch"
                  aria-checked="${galleryState.demoSwitchOn}" aria-label="开启态开关示例"
                  onclick="toggleGallerySwitch('demoSwitchOn')">
                  <span class="m3-switch-thumb" aria-hidden="true"></span>
                </button>
              </div>
              <div class="gallery-settings-divider"></div>
              <div class="gallery-settings-row">
                <div class="gallery-settings-icon">${ICONS.settings}</div>
                <div style="flex:1;min-width:0;">
                  <div class="track-title">开关行（关闭态）</div>
                  <div class="track-sub">支持独立切换状态</div>
                </div>
                <button type="button" class="m3-switch ${galleryState.demoSwitchOff ? 'on' : ''}" role="switch"
                  aria-checked="${galleryState.demoSwitchOff}" aria-label="关闭态开关示例"
                  onclick="toggleGallerySwitch('demoSwitchOff')">
                  <span class="m3-switch-thumb" aria-hidden="true"></span>
                </button>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">音质单选卡片（XMusicQualityPickerDialog）</div>
              <div class="gallery-quality-list">
                ${qualityList.map(q => `
                  <button type="button" class="gallery-quality-card ${galleryState.demoQuality === q.key ? 'active' : ''}"
                    onclick="selectGalleryQuality('${q.key}')">
                    <div class="gallery-quality-name">${q.name}</div>
                    <div class="gallery-quality-sub">${q.sub}</div>
                  </button>
                `).join('')}
              </div>
            </div>
          </div>
        </section>
      ` : ''}

      ${showCat('feedback') ? `
        <!-- 11. 状态视图与网络横幅 -->
        <section class="gallery-section" data-cat="feedback">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">状态视图与网络横幅</h3>
            <span class="gallery-compose-tag">XMusicStateViews</span>
          </div>
          <div class="gallery-stack">
            <div>
              <div class="gallery-case-label">骨架屏（renderSkeletonRows）</div>
              <div class="gallery-skeleton-card">
                ${renderSkeletonRows(2)}
              </div>
            </div>
            <div>
              <div class="gallery-case-label">空态视图（state-box）</div>
              <div class="gallery-empty-card">
                <div class="state-box compact">
                  <div class="state-icon">${ICONS.searchRounded(24)}</div>
                  <p class="state-title">没有找到相关曲目</p>
                  <p class="state-desc">换个关键词试试，或切换到其他音乐平台查看结果。</p>
                  <button type="button" class="btn-tonal-pill" onclick="showProtoToast('已重置筛选条件')">重置筛选</button>
                </div>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">错误重试态</div>
              <div class="gallery-empty-card">
                <div class="state-box compact">
                  <div class="state-icon">${ICONS.warningTriangle(24)}</div>
                  <p class="state-title">加载失败，请重试</p>
                  <p class="state-desc">网络请求超时或音源脚本返回异常。</p>
                  <button type="button" class="btn-primary-pill" onclick="showProtoToast('已触发重试加载')">重试</button>
                </div>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">局部缓存刷新失败条（.cached-error）</div>
              <div class="gallery-cached-error">
                <span>刷新歌单失败，当前展示本地缓存</span>
                <button type="button" class="text-action-btn" onclick="showProtoToast('重试刷新')">重试</button>
              </div>
            </div>
            <div>
              <div class="gallery-case-label">网络状态提示条（离线 / Wi-Fi 需认证）</div>
              <div class="gallery-stack" style="gap:6px;">
                <div class="gallery-net-banner offline">
                  <span>当前无网络连接，仅可播放本地已缓存曲目</span>
                </div>
                <div class="gallery-net-banner portal">
                  <span>当前 Wi-Fi 可能需要网页认证，请检查网络</span>
                  <button type="button" class="text-action-btn" onclick="showProtoToast('前往认证')">查看</button>
                </div>
              </div>
            </div>
          </div>
        </section>

        <!-- 12. 轻交互与弹层预览 -->
        <section class="gallery-section" data-cat="feedback">
          <div class="gallery-section-head">
            <h3 class="gallery-section-title">轻交互与弹层预览</h3>
            <span class="gallery-compose-tag">Toast / Dialog / Sheet</span>
          </div>
          <div class="gallery-action-grid">
            <button type="button" class="btn-primary-pill" onclick="showProtoToast('组件画廊：Toast 轻提示已触发')">触发 Toast</button>
            <button type="button" class="btn-tonal-pill" onclick="openGalleryDemoDialog()">打开 Dialog</button>
            <button type="button" class="btn-tonal-pill" onclick="openGalleryDemoMenu(this)">打开锚定菜单</button>
            <button type="button" class="btn-tonal-pill" onclick="openGalleryDemoSheet()">打开 BottomSheet</button>
          </div>
        </section>
      ` : ''}
    </div>

    <div id="gallery-sheet-scrim" class="gallery-sheet-scrim" onclick="if(event.target===this) closeGalleryDemoSheet()">
      <div class="gallery-sheet" role="dialog" aria-modal="true" aria-label="组件画廊底部抽屉预览">
        <div class="sheet-handle"></div>
        <div class="gallery-sheet-head">
          <h3>组件画廊 · 底部抽屉预览</h3>
          <p>遵循 Material 3 底部抽屉圆角与选项态规范</p>
        </div>
        <div class="gallery-sheet-list">
          <button type="button" class="gallery-sheet-option selected" onclick="closeGalleryDemoSheet();showProtoToast('已选择：选项 A')">
            <span class="gallery-sheet-option-title">默认选项 A</span>
            <span class="gallery-sheet-option-sub">选中态高亮描边与主色容器</span>
          </button>
          <button type="button" class="gallery-sheet-option" onclick="closeGalleryDemoSheet();showProtoToast('已选择：选项 B')">
            <span class="gallery-sheet-option-title">标准选项 B</span>
            <span class="gallery-sheet-option-sub">常规表面容器态</span>
          </button>
          <button type="button" class="gallery-sheet-option" onclick="closeGalleryDemoSheet();showProtoToast('已选择：选项 C')">
            <span class="gallery-sheet-option-title">标准选项 C</span>
            <span class="gallery-sheet-option-sub">点击任意项或遮罩均可关闭</span>
          </button>
        </div>
        <div style="margin-top:12px;display:flex;justify-content:flex-end;">
          <button type="button" class="btn-tonal-pill" onclick="closeGalleryDemoSheet()">关闭</button>
        </div>
      </div>
    </div>
  `;

  requestAnimationFrame(() => syncGalleryTabIndicator(false));
}

registerGlobals({
  openGalleryOverlay,
  closeGalleryOverlay,
  renderGalleryOverlay,
  setGalleryCategory,
  setGalleryTheme,
  onGallerySearchInput,
  clearGallerySearch,
  toggleGalleryDemoChip,
  setGalleryDemoTab,
  setGalleryDemoSeg,
  toggleGalleryPlatformMenu,
  selectGalleryPlatform,
  toggleGallerySwitch,
  selectGalleryQuality,
  openGalleryDemoDialog,
  openGalleryDemoMenu,
  openGalleryDemoSheet,
  closeGalleryDemoSheet,
});

export {
  openGalleryOverlay,
  closeGalleryOverlay,
  renderGalleryOverlay,
};
