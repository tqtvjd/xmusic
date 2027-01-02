import './comment-sheet.css';
import { registerGlobals } from '../../core/registry.js';
import { ICONS } from '../../components/icons.js';
import { state } from '../../state/store.js';
import { resolveSwitchSourcePlatform } from './switch-source-dialog.js';

const AVATAR_PALETTE = ['#E05A47', '#3B82F6', '#10B981', '#8B5CF6', '#F59E0B', '#EC4899'];

const DEMO_PHOTO_SUNSET =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 240"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#FF7A59"/><stop offset="55%" stop-color="#8B5CF6"/><stop offset="100%" stop-color="#1E1B4B"/></linearGradient></defs><rect width="320" height="240" fill="url(#g)"/><circle cx="220" cy="76" r="34" fill="#FDE68A" opacity="0.9"/><path d="M0 175 Q90 135 170 165 T320 155 L320 240 L0 240 Z" fill="#0F172A" opacity="0.72"/><text x="20" y="216" fill="#F8FAFC" font-family="sans-serif" font-size="14" font-weight="600">晚风与旧唱片</text></svg>'
  );

const DEMO_PHOTO_TICKET =
  'data:image/svg+xml;utf8,' +
  encodeURIComponent(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 240"><defs><linearGradient id="g2" x1="0" y1="0" x2="1" y2="1"><stop offset="0%" stop-color="#0EA5E9"/><stop offset="100%" stop-color="#10B981"/></linearGradient></defs><rect width="320" height="240" fill="url(#g2)"/><rect x="34" y="48" width="252" height="144" rx="16" fill="#FFFFFF" opacity="0.92"/><text x="56" y="96" fill="#0F172A" font-family="sans-serif" font-size="18" font-weight="700">十年 · 现场纪念票根</text><text x="56" y="128" fill="#475569" font-family="sans-serif" font-size="13">2024.08.19 · 体育馆</text><circle cx="252" cy="148" r="18" fill="#0EA5E9" opacity="0.22"/></svg>'
  );

const MOCK_PLATFORM_COMMENTS = {
  wy: {
    hotTotal: 1573,
    newTotal: 150232,
    hot: [
      {
        id: 'wy_h1',
        userName: '月海浪花',
        avatarColor: AVATAR_PALETTE[0],
        content: '多少人以朋友的名义默默地爱着。前奏响起的那一刻，仿佛又回到放学后的公交站台 😊',
        timeText: '2024-08-19',
        location: '浙江',
        likedCount: 181392,
        images: [DEMO_PHOTO_SUNSET],
        replies: [
          {
            id: 'wy_h1_r1',
            userName: '晚风吹过旧街',
            avatarColor: AVATAR_PALETTE[3],
            content: '十年之前，我不认识你；十年之后，列表里依然还是这首歌。',
            timeText: '2024-08-20',
            location: '江苏',
            likedCount: 2841
          },
          {
            id: 'wy_h1_r2',
            userName: '半杯冰美式',
            avatarColor: AVATAR_PALETTE[2],
            replyToUser: '晚风吹过旧街',
            content: '我也是，当年用 MP3 听的时候根本没想过一转眼真的过去了十年。',
            timeText: '2024-08-21',
            location: '上海',
            likedCount: 416
          },
          {
            id: 'wy_h1_r3',
            userName: '月海浪花',
            avatarColor: AVATAR_PALETTE[0],
            replyToUser: '半杯冰美式',
            content: '',
            images: [DEMO_PHOTO_TICKET],
            timeText: '2024-08-22',
            location: '浙江',
            likedCount: 198
          },
          {
            id: 'wy_h1_r4',
            userName: '风铃草的夏天',
            avatarColor: AVATAR_PALETTE[4],
            content: '高三晚自习下课循环最多的歌，现在听前奏还是会恍惚。',
            timeText: '2024-09-04',
            location: '成都',
            likedCount: 95
          }
        ]
      },
      {
        id: 'wy_h2',
        userName: '林深见鹿',
        avatarColor: AVATAR_PALETTE[1],
        content: '有些歌不是听懂了才喜欢，而是等真正经历过某段告别，才明白歌词里每个停顿的重量 ❤️',
        timeText: '2023-11-03',
        location: '广东',
        likedCount: 42910,
        replies: []
      },
      {
        id: 'wy_h3',
        userName: '北纬30度的雨',
        avatarColor: AVATAR_PALETTE[2],
        content: '耳机里循环了一整晚，窗外刚好在下小雨，情绪一下子就安静下来了。',
        timeText: '2025-02-14',
        location: '四川',
        likedCount: 8932,
        replies: []
      }
    ],
    hotPage2: [
      {
        id: 'wy_h4',
        userName: '夏夜汽水',
        avatarColor: AVATAR_PALETTE[3],
        content: '从 MP3 时代听到现在，换了好几台手机，这首歌永远在默认收藏第一页。',
        timeText: '2025-06-01',
        location: '北京',
        likedCount: 3120,
        replies: []
      }
    ],
    new: [
      {
        id: 'wy_n1',
        userName: '困了的博_',
        avatarColor: AVATAR_PALETTE[4],
        content: '人的一生会有几个十年，从初中听到工作，感恩所有相遇 ✨',
        timeText: '刚刚',
        location: '浙江',
        likedCount: 1,
        replies: []
      },
      {
        id: 'wy_n2',
        userName: '海盐苏打',
        avatarColor: AVATAR_PALETTE[5],
        content: '深夜写代码的时候随机到这首，忍不住停下来听完副歌。',
        timeText: '12 分钟前',
        location: '上海',
        likedCount: 4,
        replies: []
      }
    ],
    newPage2: [
      {
        id: 'wy_n3',
        userName: '山月不知心',
        avatarColor: AVATAR_PALETTE[1],
        content: '打卡 2026 年末，希望明年一切顺遂。',
        timeText: '1 小时前',
        location: '湖北',
        likedCount: 0,
        replies: []
      }
    ]
  },
  tx: {
    hotTotal: 2703,
    newTotal: 63242,
    hot: [
      {
        id: 'tx_h1',
        userName: '若',
        avatarColor: AVATAR_PALETTE[2],
        content: '渐进式的叙事手法来演唱，听着有种久违的画面感 😘',
        timeText: '2024-05-11',
        location: '广东',
        likedCount: 4590,
        replyTotalCount: 4,
        replies: [
          {
            id: 'tx_h1_r1',
            userName: '南风过境',
            content: '主歌克制，副歌释放，编曲至今不过时。',
            timeText: '2024-05-12',
            location: '福建'
          }
        ],
        remoteReplies: [
          {
            id: 'tx_h1_r2',
            userName: '晚安地球人',
            content: '每次听到间奏都会想起初中用 MP3 单曲循环的夏天。',
            timeText: '2024-06-01',
            location: '浙江'
          },
          {
            id: 'tx_h1_r3',
            userName: '阿良',
            content: '编曲细节真的很耐听！',
            timeText: '2024-07-19',
            location: '上海'
          }
        ]
      },
      {
        id: 'tx_h2',
        userName: '陈先生的麦田',
        avatarColor: AVATAR_PALETTE[0],
        content: '前奏钢琴一出来就起鸡皮疙瘩，百听不厌 🔥',
        timeText: '2025-01-08',
        location: '湖南',
        likedCount: 1620,
        replies: []
      }
    ],
    hotPage2: [],
    new: [
      {
        id: 'tx_n1',
        userName: '弑破',
        avatarColor: AVATAR_PALETTE[3],
        content: '10 年！我收藏你应该也快 10 年了 😂',
        timeText: '5 分钟前',
        location: '广东',
        likedCount: 1,
        replies: []
      }
    ],
    newPage2: []
  },
  kw: {
    hotTotal: 551,
    newTotal: 8407,
    hot: [
      {
        id: 'kw_h1',
        userName: '旧城以西',
        avatarColor: AVATAR_PALETTE[4],
        content: '有时候我们喜欢一首歌，不是因为歌唱得多好听，而是因为歌词写得像自己。',
        timeText: '2024-09-02',
        location: '',
        likedCount: 6494,
        replyTotalCount: 45,
        previewOnly: true,
        replies: [
          {
            id: 'kw_h1_r1',
            userName: '微光',
            content: '同感，尤其是夜晚戴上耳机的时候。',
            timeText: '2024-09-03',
            location: ''
          },
          { id: 'kw_h1_r2', userName: '南风', content: '听到前奏就想起那年夏天。' },
          { id: 'kw_h1_r3', userName: '小满', content: '我也喜欢这句。' }
        ]
      }
    ],
    hotPage2: [],
    new: [
      {
        id: 'kw_n1',
        userName: 'lolita',
        avatarColor: AVATAR_PALETTE[5],
        content: '十年之后再听依然会心动。',
        timeText: '20 分钟前',
        location: '',
        likedCount: 1,
        replies: []
      }
    ],
    newPage2: []
  },
  mg: {
    hotTotal: 155,
    newTotal: 6229,
    hot: [
      {
        id: 'mg_h1',
        userName: '一只小魔咕',
        avatarColor: AVATAR_PALETTE[1],
        content: '这首歌陪伴你走过了几年？每一句都像在翻旧相册。',
        timeText: '2025-03-19',
        location: '',
        likedCount: 1268,
        replies: []
      }
    ],
    hotPage2: [],
    new: [
      {
        id: 'mg_n1',
        userName: '晴朗午后',
        avatarColor: AVATAR_PALETTE[2],
        content: '经典旋律永远不会过时 👍',
        timeText: '38 分钟前',
        location: '',
        likedCount: 2,
        replies: []
      }
    ],
    newPage2: []
  },
  kg: {
    hotTotal: 333832,
    newTotal: 333832,
    hot: [
      {
        id: 'kg_h1',
        userName: '时间胶囊',
        avatarColor: AVATAR_PALETTE[3],
        content: '十年前在这里留过言的人，如今都过得还好吗？',
        timeText: '2023-12-15',
        location: '',
        likedCount: 54365,
        replies: [
          {
            id: 'kg_h1_r1',
            userName: '风筝线',
            content: '回来签到了，一切安好！',
            timeText: '2026-12-28',
            location: '山西'
          }
        ]
      }
    ],
    hotPage2: [],
    new: [
      {
        id: 'kg_n1',
        userName: '绾绾红',
        avatarColor: AVATAR_PALETTE[0],
        content: '来，我也留一个 2026.12.28 的足迹，想看看十年后的自己。',
        timeText: '刚刚',
        location: '山西',
        likedCount: 0,
        replies: []
      }
    ],
    newPage2: []
  }
};

function createEmptyTabState() {
  return {
    loaded: false,
    loading: false,
    error: null,
    items: [],
    totalCount: null,
    hasMore: false,
    page: 1
  };
}

const commentState = {
  open: false,
  lockedTrackId: null,
  activeTab: 'hot',
  demoMode: 'normal', // normal | loading | empty | error | unsupported
  sessionId: 0,
  expandedReplyRoots: new Set(),
  loadingReplyRoots: new Set(),
  tabs: {
    hot: createEmptyTabState(),
    new: createEmptyTabState()
  }
};

let loadTimer = null;
const replyTimers = new Map();

function cloneCommentItem(item) {
  return {
    ...item,
    images: Array.isArray(item.images) ? [...item.images] : undefined,
    replies: (item.replies || []).map(r => ({
      ...r,
      images: Array.isArray(r.images) ? [...r.images] : undefined
    })),
    remoteReplies: (item.remoteReplies || []).map(r => ({
      ...r,
      images: Array.isArray(r.images) ? [...r.images] : undefined
    }))
  };
}

function clearReplyAsyncState() {
  for (const timerId of replyTimers.values()) {
    clearTimeout(timerId);
  }
  replyTimers.clear();
  commentState.expandedReplyRoots.clear();
  commentState.loadingReplyRoots.clear();
  commentState.sessionId += 1;
}

function resolveCommentPlatformMeta(track) {
  const effectivePlatform = state.switchedTrackPlatforms[track.id] || track.platform;
  const meta = resolveSwitchSourcePlatform(effectivePlatform);
  const label = state.showOriginalPlatformName ? meta.name : meta.alias;
  return { id: meta.id, label };
}

function resolveEffectiveMode() {
  if (commentState.demoMode !== 'normal') return commentState.demoMode;
  if (state.viewState === 'loading') return 'loading';
  if (state.viewState === 'empty') return 'empty';
  if (state.viewState === 'error') return 'error';
  return 'normal';
}

function formatLikes(count) {
  if (count == null || count <= 0) return '';
  if (count >= 10000) return `${(count / 10000).toFixed(1).replace(/\.0$/, '')}w`;
  return String(count);
}

function formatCommentTimeDisplay(timeText) {
  if (!timeText) return '';
  const match = String(timeText).trim().match(/^(\d{4})-(\d{2}-\d{2})$/);
  if (match && Number(match[1]) === new Date().getFullYear()) {
    return match[2];
  }
  return String(timeText);
}

function loadCommentTab(tabKey, reset = false) {
  clearTimeout(loadTimer);
  const tab = commentState.tabs[tabKey];
  if (!tab) return;
  if (reset) {
    commentState.tabs[tabKey] = createEmptyTabState();
  }
  const target = commentState.tabs[tabKey];
  target.loading = true;
  target.error = null;
  renderCommentSheet();

  const mode = resolveEffectiveMode();
  if (mode === 'loading') return;

  loadTimer = setTimeout(() => {
    if (!commentState.open) return;
    if (mode === 'error') {
      target.loading = false;
      target.loaded = true;
      target.error = '评论加载失败，请检查网络连接后重试';
      renderCommentSheet();
      return;
    }
    if (mode === 'empty' || mode === 'unsupported') {
      target.loading = false;
      target.loaded = true;
      target.items = [];
      target.totalCount = 0;
      target.hasMore = false;
      renderCommentSheet();
      return;
    }
    const track = findTrackById(commentState.lockedTrackId);
    const meta = resolveCommentPlatformMeta(track);
    const dataset = MOCK_PLATFORM_COMMENTS[meta.id] || MOCK_PLATFORM_COMMENTS.wy;
    const list = tabKey === 'hot' ? dataset.hot : dataset.new;
    const page2 = tabKey === 'hot' ? dataset.hotPage2 : dataset.newPage2;
    target.loading = false;
    target.loaded = true;
    target.page = 1;
    target.items = list.map(cloneCommentItem);
    target.totalCount = tabKey === 'hot' ? dataset.hotTotal : dataset.newTotal;
    target.hasMore = page2.length > 0;
    renderCommentSheet();
  }, 240);
}

function loadMoreComments() {
  const tabKey = commentState.activeTab;
  const target = commentState.tabs[tabKey];
  if (!target || target.loading || !target.hasMore) return;
  const track = findTrackById(commentState.lockedTrackId);
  const meta = resolveCommentPlatformMeta(track);
  const dataset = MOCK_PLATFORM_COMMENTS[meta.id] || MOCK_PLATFORM_COMMENTS.wy;
  const extra = tabKey === 'hot' ? dataset.hotPage2 : dataset.newPage2;
  const existingIds = new Set(target.items.map(i => i.id));
  for (const item of extra) {
    if (!existingIds.has(item.id)) {
      target.items.push(cloneCommentItem(item));
      existingIds.add(item.id);
    }
  }
  target.page += 1;
  target.hasMore = false;
  renderCommentSheet(true);
}

function renderCommentSkeletonHtml() {
  return `
    <div class="comment-skeleton-list" aria-busy="true" aria-label="评论加载中">
      ${[0, 1, 2, 3].map(() => `
        <div class="comment-skeleton-item">
          <div class="skeleton comment-skeleton-avatar"></div>
          <div class="comment-skeleton-body">
            <div class="skeleton" style="width:36%;height:12px;"></div>
            <div class="skeleton" style="width:24%;height:10px;"></div>
            <div class="skeleton" style="width:94%;height:14px;"></div>
            <div class="skeleton" style="width:72%;height:14px;"></div>
          </div>
        </div>
      `).join('')}
    </div>
  `;
}

function renderCommentImagesHtml(images, isReply = false) {
  if (!images || !images.length) return '';
  return `
    <div class="comment-images">
      ${images.map((url, idx) => `
        <button type="button" class="comment-thumb ${isReply ? 'reply' : ''}" aria-label="查看大图 ${idx + 1}" onclick="openCommentPhotoPreview(this.dataset.src, this)" data-src="${escapeHtml(url)}">
          <img src="${escapeHtml(url)}" alt="评论附图 ${idx + 1}" loading="lazy" />
        </button>
      `).join('')}
    </div>
  `;
}

function renderFloorNodeHtml(reply, rootAuthorName) {
  const likesText = formatLikes(reply.likedCount);
  const initial = escapeHtml((reply.userName || '?').trim().slice(0, 1).toUpperCase());
  const isOp = reply.userName === rootAuthorName;
  const hasContent = Boolean(reply.content && reply.content.trim());

  return `
    <div class="comment-floor-node">
      <div class="comment-floor-head">
        <div class="comment-floor-user">
          <span class="comment-floor-avatar" style="background:${reply.avatarColor || AVATAR_PALETTE[2]};" aria-hidden="true">${initial}</span>
          <span class="comment-reply-author">${escapeHtml(reply.userName)}</span>
          ${isOp ? '<span class="comment-op-badge">楼主</span>' : ''}
        </div>
        ${likesText ? `
          <div class="comment-floor-like" aria-label="点赞数 ${likesText}">
            <svg width="11" height="11" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
              <path d="M7 10v12"/><path d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88z"/>
            </svg>
            <span>${likesText}</span>
          </div>
        ` : ''}
      </div>
      ${(hasContent || reply.replyToUser) ? `
        <div class="comment-floor-text" ${hasContent ? `role="button" tabindex="0" title="点击复制评论" onclick="copyCommentText('${escapeHtml(reply.id)}')" onkeydown="if(event.key==='Enter'||event.key===' '){event.preventDefault();copyCommentText('${escapeHtml(reply.id)}');}"` : ''}>
          ${reply.replyToUser ? `<span class="comment-reply-target">回复 @${escapeHtml(reply.replyToUser)}</span>` : ''}${escapeHtml(reply.content || '')}
        </div>
      ` : ''}
      ${renderCommentImagesHtml(reply.images, true)}
      ${(reply.timeText || reply.location) ? `
        <div class="comment-floor-meta">${escapeHtml(formatCommentTimeDisplay(reply.timeText))}${reply.location ? ` · ${escapeHtml(reply.location)}` : ''}</div>
      ` : ''}
    </div>
  `;
}

function renderCommentItemHtml(item) {
  const likesText = formatLikes(item.likedCount);
  const initial = escapeHtml((item.userName || '?').trim().slice(0, 1).toUpperCase());
  const allReplies = item.replies || [];
  const isExpanded = commentState.expandedReplyRoots.has(item.id);
  const isLoadingReplies = commentState.loadingReplyRoots.has(item.id);
  const totalCount = Math.max(allReplies.length, item.replyTotalCount || 0);
  const previewOnly = item.previewOnly && allReplies.length <= 3;
  const visibleReplies = isExpanded || previewOnly ? allReplies : allReplies.slice(0, 2);
  const hiddenCount = Math.max(0, totalCount - visibleReplies.length);
  const showToggle = !previewOnly && (totalCount > 2 || (isExpanded && allReplies.length > 2) || isLoadingReplies);

  const hasAnyReplies = allReplies.length > 0 || totalCount > 0;
  const repliesHtml = hasAnyReplies
    ? `
      <div class="comment-replies">
        ${visibleReplies.map(r => renderFloorNodeHtml(r, item.userName)).join('')}
        ${showToggle ? `
          <button type="button" class="comment-replies-toggle" ${isLoadingReplies ? 'disabled' : ''} onclick="toggleCommentReplies('${escapeHtml(item.id)}')">
            ${isLoadingReplies ? '正在加载回复…' : (isExpanded ? (hiddenCount === 0 ? '收起回复' : '查看更多回复') : `展开其余 ${hiddenCount} 条回复`)}
          </button>
        ` : ''}
      </div>
    `
    : '';

  return `
    <article class="comment-item">
      <div class="comment-avatar" style="background:${item.avatarColor || AVATAR_PALETTE[0]};" aria-hidden="true">${initial}</div>
      <div class="comment-main">
        <div class="comment-item-head">
          <div class="comment-user-meta">
            <div class="comment-user-name">${escapeHtml(item.userName)}</div>
            <div class="comment-sub-meta">
              ${escapeHtml([formatCommentTimeDisplay(item.timeText), item.location].filter(Boolean).join(' · '))}
            </div>
          </div>
          ${likesText ? `
            <div class="comment-like" aria-label="点赞数 ${likesText}">
              <svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
                <path d="M7 10v12"/><path d="M15 5.88 14 10h5.83a2 2 0 0 1 1.92 2.56l-2.33 8A2 2 0 0 1 17.5 22H4a2 2 0 0 1-2-2v-8a2 2 0 0 1 2-2h2.76a2 2 0 0 0 1.79-1.11L12 2a3.13 3.13 0 0 1 3 3.88z"/>
              </svg>
              <span>${likesText}</span>
            </div>
          ` : ''}
        </div>
        ${item.content ? `<div class="comment-content" role="button" tabindex="0" title="点击复制评论" onclick="copyCommentText('${escapeHtml(item.id)}')" onkeydown="if(event.key==='Enter'||event.key===' '){event.preventDefault();copyCommentText('${escapeHtml(item.id)}');}">${escapeHtml(item.content)}</div>` : ''}
        ${renderCommentImagesHtml(item.images, false)}
        ${repliesHtml}
      </div>
    </article>
  `;
}

function renderCommentBodyHtml(tab, mode) {
  if (mode === 'unsupported') {
    return `
      <div class="state-box compact" role="status">
        <div class="state-icon" aria-hidden="true">${ICONS.musicNoteRounded || ''}</div>
        <p class="state-title">当前曲目暂不支持查看评论</p>
        <p class="state-desc">本地音频或暂未开放公开评论接口的平台不支持评论展示。</p>
      </div>
    `;
  }
  if (mode === 'loading' || tab.loading) {
    return renderCommentSkeletonHtml();
  }
  if (mode === 'error' || tab.error) {
    return `
      <div class="state-box compact" role="status">
        <p class="state-title">评论加载失败</p>
        <p class="state-desc">${escapeHtml(tab.error || '请求失败，请检查网络连接后重试')}</p>
        <button type="button" class="btn-primary-pill" style="margin-top:10px;" onclick="retryComments()">重新加载</button>
      </div>
    `;
  }
  if (mode === 'empty' || !tab.items.length) {
    return `
      <div class="state-box compact" role="status">
        <p class="state-title">暂无公开评论</p>
        <p class="state-desc">这首歌曲还没有可展示的公开评论内容。</p>
      </div>
    `;
  }
  return `
    <div>
      ${tab.items.map(renderCommentItemHtml).join('')}
      <div class="comment-footer">
        ${tab.hasMore
          ? `<span class="comment-no-more">正在加载更多评论…</span>`
          : `<span class="comment-no-more">已显示全部示例评论（仅只读展示）</span>`
        }
      </div>
    </div>
  `;
}

function renderCommentSheet(preserveScroll = false) {
  const el = document.getElementById('comment-sheet');
  if (!el) return;
  if (!commentState.open) return;
  const prevScrollTop = preserveScroll ? (el.querySelector('.comment-scroll')?.scrollTop || 0) : 0;

  const track = findTrackById(commentState.lockedTrackId || state.currentTrackId);
  const currentTrack = findTrackById(state.currentTrackId);
  const meta = resolveCommentPlatformMeta(track);
  const mode = resolveEffectiveMode();
  const tab = commentState.tabs[commentState.activeTab];
  const trackChanged = Boolean(commentState.lockedTrackId && commentState.lockedTrackId !== state.currentTrackId);

  const hotCount = commentState.tabs.hot.totalCount;
  const newCount = commentState.tabs.new.totalCount;

  el.innerHTML = `
    <div class="comment-grip" aria-hidden="true"><div class="sheet-handle"></div></div>
    <div class="comment-header">
      <div class="comment-header-meta">
        <div class="comment-title-row">
          <h3 id="comment-sheet-title" class="comment-sheet-title">${escapeHtml(maybeLong(track.name))}</h3>
          <span class="comment-platform-badge">${escapeHtml(meta.label)}</span>
        </div>
        <div class="comment-track-sub">${escapeHtml(track.artist)}${track.album ? ` · ${escapeHtml(track.album)}` : ''}</div>
      </div>
      <div class="comment-actions">
        <button type="button" class="icon-btn comment-size" aria-label="全屏查看评论">
          <svg class="comment-size-icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path class="comment-expand" d="M14 4h6v6m0-6-7 7M10 20H4v-6m0 6 7-7"/>
            <path class="comment-collapse" d="M20 10h-6V4m0 6 7-7M4 14h6v6m0-6-7 7"/>
          </svg>
        </button>
        <button type="button" class="icon-btn" onclick="closeCommentSheet()" aria-label="关闭评论">${ICONS.closeRounded}</button>
      </div>
    </div>

    ${trackChanged ? `
      <div class="comment-sync-banner" role="status">
        <span class="comment-sync-banner-text">当前已切换播放：${escapeHtml(currentTrack.name)}</span>
        <button type="button" class="comment-sync-btn" onclick="syncCommentToCurrentTrack()">切换评论</button>
      </div>
    ` : ''}

    ${mode === 'unsupported' ? '' : `
      <div class="comment-toolbar">
        <div class="comment-tabs" role="tablist" aria-label="评论排序">
          <button type="button" role="tab" aria-selected="${commentState.activeTab === 'hot'}" class="comment-tab ${commentState.activeTab === 'hot' ? 'active' : ''}" onclick="switchCommentTab('hot')">
            热门评论${hotCount != null && mode === 'normal' ? ` (${hotCount})` : ''}
          </button>
          <button type="button" role="tab" aria-selected="${commentState.activeTab === 'new'}" class="comment-tab ${commentState.activeTab === 'new' ? 'active' : ''}" onclick="switchCommentTab('new')">
            最新评论${newCount != null && mode === 'normal' ? ` (${newCount})` : ''}
          </button>
        </div>
        <button type="button" class="icon-btn comment-refresh-btn" onclick="retryComments()" aria-label="刷新评论" title="刷新评论">
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">
            <path d="M21 12a9 9 0 1 1-2.64-6.36"/><path d="M21 3v6h-6"/>
          </svg>
        </button>
      </div>
    `}

    <div class="comment-scroll" onscroll="handleCommentScroll(this)">
      ${renderCommentBodyHtml(tab, mode)}
    </div>
  `;
  updateCommentSizeLabel();
  const scrollBox = el.querySelector('.comment-scroll');
  if (scrollBox) {
    if (preserveScroll && prevScrollTop > 0) {
      scrollBox.scrollTop = prevScrollTop;
    }
    requestAnimationFrame(() => checkAutoLoadMore(scrollBox));
  }
}

function checkAutoLoadMore(scrollBox) {
  if (!commentState.open || !scrollBox) return;
  const tab = commentState.tabs[commentState.activeTab];
  if (!tab || !tab.loaded || tab.loading || !tab.hasMore || tab.error) return;
  if (scrollBox.scrollTop + scrollBox.clientHeight >= scrollBox.scrollHeight - 40) {
    loadMoreComments();
  }
}

function handleCommentScroll(scrollBox) {
  checkAutoLoadMore(scrollBox);
}

const commentSheet = document.getElementById('comment-sheet');
let commentDrag = null;

function updateCommentSizeLabel() {
  const button = commentSheet.querySelector('.comment-size');
  const label = commentSheet.classList.contains('expanded') ? '退出全屏评论' : '全屏查看评论';
  button.title = label;
  button.setAttribute('aria-label', label);
}

function setCommentExpanded(expanded) {
  commentSheet.classList.toggle('expanded', expanded);
  updateCommentSizeLabel();
}

commentSheet.addEventListener('click', event => {
  if (event.target.closest('.comment-size')) {
    setCommentExpanded(!commentSheet.classList.contains('expanded'));
  }
});

// 只有标题和把手参与拖动。捕获在外层，加载更多导致内容刷新时仍可结束手势。
commentSheet.addEventListener('pointerdown', event => {
  if (!event.isPrimary || event.button !== 0 || event.target.closest('button') ||
      !event.target.closest('.comment-grip, .comment-header')) return;
  const height = commentSheet.parentElement.getBoundingClientRect().height;
  const range = height * .24;
  const start = (commentSheet.getBoundingClientRect().height - height * .76) / range;
  commentDrag = { id: event.pointerId, y: event.clientY, range, start, progress: start };
  commentSheet.setPointerCapture(event.pointerId);
});

commentSheet.addEventListener('pointermove', event => {
  if (commentDrag?.id !== event.pointerId) return;
  const delta = commentDrag.y - event.clientY;
  commentDrag.progress = Math.max(0, Math.min(1, commentDrag.start + delta / commentDrag.range));
  commentSheet.classList.add('dragging');
  commentSheet.style.setProperty('--comment-progress', commentDrag.progress);
});

function finishCommentDrag(event) {
  if (commentDrag?.id !== event.pointerId) return;
  if (event.type === 'pointerup') setCommentExpanded(commentDrag.progress >= .5);
  commentDrag = null;
  commentSheet.classList.remove('dragging');
  commentSheet.style.removeProperty('--comment-progress');
}

commentSheet.addEventListener('pointerup', finishCommentDrag);
commentSheet.addEventListener('lostpointercapture', finishCommentDrag);
commentSheet.addEventListener('transitionend', event => {
  if (event.target === commentSheet && event.propertyName === 'height') {
    checkAutoLoadMore(commentSheet.querySelector('.comment-scroll'));
  }
});

document.addEventListener('keydown', event => {
  if (!commentState.open || event.key !== 'Escape' || event.isComposing || event.repeat) return;
  event.preventDefault();
  event.stopPropagation();
  if (document.getElementById('photo-preview-scrim').classList.contains('active')) closeCommentPhotoPreview();
  else if (commentSheet.classList.contains('expanded')) setCommentExpanded(false);
  else closeCommentSheet();
}, true);

function openCommentSheet(demoMode = 'normal') {
  clearTimeout(loadTimer);
  clearReplyAsyncState();
  commentSheet.classList.remove('expanded');
  commentState.open = true;
  commentState.demoMode = demoMode;
  commentState.lockedTrackId = state.currentTrackId;
  commentState.activeTab = 'hot';
  commentState.tabs = {
    hot: createEmptyTabState(),
    new: createEmptyTabState()
  };
  document.getElementById('comment-scrim')?.classList.add('active');
  loadCommentTab('hot', true);
}

function closeCommentSheet() {
  clearTimeout(loadTimer);
  clearReplyAsyncState();
  closeCommentPhotoPreview();
  if (commentDrag) finishCommentDrag({ pointerId: commentDrag.id });
  commentState.open = false;
  commentState.demoMode = 'normal';
  document.getElementById('comment-scrim')?.classList.remove('active');
}

function switchCommentTab(tabKey) {
  if (tabKey !== 'hot' && tabKey !== 'new') return;
  if (commentState.activeTab === tabKey) return;
  commentState.activeTab = tabKey;
  const tab = commentState.tabs[tabKey];
  if (!tab.loaded && !tab.loading) {
    loadCommentTab(tabKey, false);
  } else {
    renderCommentSheet();
  }
}

function syncCommentToCurrentTrack() {
  clearTimeout(loadTimer);
  clearReplyAsyncState();
  closeCommentPhotoPreview();
  commentState.demoMode = 'normal';
  commentState.lockedTrackId = state.currentTrackId;
  commentState.tabs = {
    hot: createEmptyTabState(),
    new: createEmptyTabState()
  };
  loadCommentTab(commentState.activeTab, true);
}

function retryComments() {
  clearTimeout(loadTimer);
  clearReplyAsyncState();
  commentState.demoMode = 'normal';
  loadCommentTab(commentState.activeTab, true);
}

function findCommentById(list, targetId) {
  for (const item of list || []) {
    if (item.id === targetId) return item;
    if (item.replies?.length) {
      const hit = findCommentById(item.replies, targetId);
      if (hit) return hit;
    }
  }
  return null;
}

function toggleCommentReplies(rootId) {
  if (commentState.loadingReplyRoots.has(rootId)) return;
  const tab = commentState.tabs[commentState.activeTab];
  const item = tab?.items.find(i => i.id === rootId);
  if (item && item.remoteReplies?.length && !item._remoteMerged) {
    const reqSession = commentState.sessionId;
    commentState.loadingReplyRoots.add(rootId);
    renderCommentSheet(true);
    const prevTimer = replyTimers.get(rootId);
    if (prevTimer) clearTimeout(prevTimer);
    const timerId = setTimeout(() => {
      replyTimers.delete(rootId);
      if (!commentState.open || commentState.sessionId !== reqSession) return;
      commentState.loadingReplyRoots.delete(rootId);
      const existing = new Set((item.replies || []).map(r => r.id));
      for (const r of item.remoteReplies) {
        if (!existing.has(r.id)) item.replies.push(r);
      }
      item._remoteMerged = true;
      item.replyTotalCount = item.replies.length;
      commentState.expandedReplyRoots.add(rootId);
      renderCommentSheet(true);
    }, 220);
    replyTimers.set(rootId, timerId);
    return;
  }
  if (commentState.expandedReplyRoots.has(rootId)) {
    commentState.expandedReplyRoots.delete(rootId);
  } else {
    commentState.expandedReplyRoots.add(rootId);
  }
  renderCommentSheet(true);
}

function copyCommentText(commentId) {
  const tab = commentState.tabs[commentState.activeTab];
  const item = findCommentById(tab?.items, commentId);
  if (!item) return;
  navigator.clipboard?.writeText?.(item.content).catch(() => {});
  showProtoToast('已复制评论内容');
}

function onCommentCurrentTrackChanged() {
  if (commentState.open) renderCommentSheet();
}

function syncCommentEntryVisibility() {
  const btn = document.getElementById('fp-comment-btn');
  if (btn) btn.hidden = !state.showCommentEntry;
}

function toggleCommentEntry() {
  state.showCommentEntry = !state.showCommentEntry;
  syncCommentEntryVisibility();
  globalThis.renderDisplayOverlay?.();
}

function previewCommentScenario(scenario) {
  jumpTo('player-cover');
  if (scenario === 'nested') {
    commentState.expandedReplyRoots.add('wy_h1');
    openCommentSheet('normal');
    return;
  }
  if (scenario === 'track-changed') {
    openCommentSheet('normal');
    const prevId = commentState.lockedTrackId;
    const next = state.queue.find(q => q.id !== prevId);
    if (next) {
      state.currentTrackId = next.id;
      renderMiniAndFullPlayer();
    }
    return;
  }
  openCommentSheet(scenario);
}

let previewZoomed = false;
let previewTapTimer = null;

function openCommentPhotoPreview(url, thumbEl) {
  clearTimeout(previewTapTimer);
  previewTapTimer = null;
  const scrim = document.getElementById('photo-preview-scrim');
  if (!scrim) return;
  previewZoomed = false;
  const img = scrim.querySelector('.photo-preview-img');
  if (!img) return;
  img.src = url;
  img.classList.remove('zoomed');
  img.style.transition = 'none';

  const reduceMotion = window.matchMedia?.('(prefers-reduced-motion: reduce)').matches;
  const phoneRect = document.getElementById('phone')?.getBoundingClientRect();
  const thumbRect = thumbEl?.getBoundingClientRect();

  if (!reduceMotion && phoneRect && thumbRect && thumbRect.width > 0) {
    const startX = thumbRect.left + thumbRect.width / 2 - (phoneRect.left + phoneRect.width / 2);
    const startY = thumbRect.top + thumbRect.height / 2 - (phoneRect.top + phoneRect.height / 2);
    const startScale = Math.max(0.18, thumbRect.width / Math.max(1, phoneRect.width - 28));
    img.style.transform = `translate(${startX}px, ${startY}px) scale(${startScale})`;
    img.style.borderRadius = '24px';
    scrim.classList.add('active');
    requestAnimationFrame(() => {
      requestAnimationFrame(() => {
        img.style.transition = '';
        img.style.transform = 'translate(0px, 0px) scale(1)';
        img.style.borderRadius = '10px';
      });
    });
  } else {
    img.style.transform = 'translate(0px, 0px) scale(1)';
    scrim.classList.add('active');
  }
}

function closeCommentPhotoPreview() {
  clearTimeout(previewTapTimer);
  previewZoomed = false;
  const scrim = document.getElementById('photo-preview-scrim');
  if (!scrim) return;
  scrim.classList.remove('active');
}

function handlePhotoPreviewStageClick(event) {
  const img = document.querySelector('#photo-preview-scrim .photo-preview-img');
  if (event.target !== img) {
    closeCommentPhotoPreview();
    return;
  }
  if (previewTapTimer) {
    clearTimeout(previewTapTimer);
    previewTapTimer = null;
    previewZoomed = !previewZoomed;
    img.classList.toggle('zoomed', previewZoomed);
    img.style.transform = previewZoomed ? 'scale(2.35)' : 'translate(0px, 0px) scale(1)';
  } else {
    previewTapTimer = setTimeout(() => {
      previewTapTimer = null;
      closeCommentPhotoPreview();
    }, 220);
  }
}

registerGlobals({
  openCommentSheet,
  closeCommentSheet,
  switchCommentTab,
  syncCommentToCurrentTrack,
  loadMoreComments,
  handleCommentScroll,
  retryComments,
  copyCommentText,
  toggleCommentReplies,
  openCommentPhotoPreview,
  closeCommentPhotoPreview,
  handlePhotoPreviewStageClick,
  onCommentCurrentTrackChanged,
  syncCommentEntryVisibility,
  toggleCommentEntry,
  previewCommentScenario,
  renderCommentSheet,
  isCommentSheetOpen: () => commentState.open,
});

export {
  openCommentSheet,
  closeCommentSheet,
  switchCommentTab,
  syncCommentToCurrentTrack,
  loadMoreComments,
  handleCommentScroll,
  retryComments,
  copyCommentText,
  toggleCommentReplies,
  openCommentPhotoPreview,
  closeCommentPhotoPreview,
  handlePhotoPreviewStageClick,
  onCommentCurrentTrackChanged,
  syncCommentEntryVisibility,
  toggleCommentEntry,
  previewCommentScenario,
  renderCommentSheet,
};
