// 公有样式（保持与原单文件一致的级联顺序）
import './styles/tokens.css';
import './styles/console.css';
import './styles/shell.css';
import './styles/components.css';

// 公有数据、状态与组件
import './state/mock/tracks.js';
import './state/mock/lyrics.js';
import './state/store.js';
import './components/icons.js';
import './components/common.js';
import './components/Gallery.js';

// 独立页面模块（各页面内部自动引入各自独有的 .css）
import './pages/discover/discover.js';
import { inviteSpring } from './pages/discover/spring-invite.js';
import './pages/songlist-detail/songlist-detail.js';
import './pages/artist-detail/artist-detail.js';
import './pages/album-detail/album-detail.js';
import './pages/leaderboard/leaderboard.js';
import './pages/search/search.js';
import './pages/mine/mine.js';
import './pages/local-music/local-music.js';
import './pages/cached-audio/cached-audio.js';
import './pages/favorites/favorites.js';
import './pages/settings/settings.js';
import './pages/player/audio-effects.js';
import './pages/player/player.js';
import './pages/player/comment-sheet.js';
import './pages/player/lyrics.js';

import './styles/scene.css';
import './styles/skin-components.css';
import './styles/skin-surfaces.css';
import './styles/skin-home.css';
import './styles/home-scene.css';
import './skins/scene-stack.js';
import './styles/player-template.css';
import './pages/player/mini-texture.css';
import './pages/player/immersive.css';
import './styles/secondary-template.css';
import { initializeSkins } from './skins/skin-manager.js';

// 路由与原型初始化启动
import './state/router.js';

// 所有 CSS 与页面首屏 DOM 就绪后再解除加载遮罩，避免首帧 FOUC 闪烁
initializeSkins().finally(() => requestAnimationFrame(() => {
  document.documentElement.classList.remove('proto-loading');
  inviteSpring();
}));
