import { registerGlobals } from '../../core/registry.js';

/* ============================================================
   6 套主流主题色 + 动态取色模拟色板
   ============================================================ */
const THEME_PRESETS = {
  coral: {
    name: '珊瑚红',
    swatch: '#FA2D48',
    light: { p: '#FA2D48', onP: '#FFFFFF', pc: '#FFE4E8', onPc: '#8C0D22', glow: 'rgba(250,45,72,0.22)' },
    dark:  { p: '#FF4D67', onP: '#1A0408', pc: '#4A1420', onPc: '#FFD9DF', glow: 'rgba(255,77,103,0.24)' }
  },
  blue: {
    name: '碧空蓝',
    swatch: '#007AFF',
    light: { p: '#007AFF', onP: '#FFFFFF', pc: '#E1F0FF', onPc: '#003A75', glow: 'rgba(0,122,255,0.22)' },
    dark:  { p: '#4DA3FF', onP: '#001D3D', pc: '#0A315C', onPc: '#D1E7FF', glow: 'rgba(77,163,255,0.24)' }
  },
  emerald: {
    name: '翡翠绿',
    swatch: '#10B981',
    light: { p: '#10B981', onP: '#FFFFFF', pc: '#D1FAE5', onPc: '#065F46', glow: 'rgba(16,185,129,0.22)' },
    dark:  { p: '#34D399', onP: '#022C22', pc: '#064E3B', onPc: '#A7F3D0', glow: 'rgba(52,211,153,0.24)' }
  },
  violet: {
    name: '星云紫',
    swatch: '#7C3AED',
    light: { p: '#7C3AED', onP: '#FFFFFF', pc: '#EDE9FE', onPc: '#4C1D95', glow: 'rgba(124,58,237,0.22)' },
    dark:  { p: '#A78BFA', onP: '#1E0B4B', pc: '#3B1A78', onPc: '#DDD6FE', glow: 'rgba(167,139,250,0.24)' }
  },
  amber: {
    name: '琥珀橙',
    swatch: '#F97316',
    light: { p: '#F97316', onP: '#FFFFFF', pc: '#FFEDD5', onPc: '#7C2D12', glow: 'rgba(249,115,22,0.22)' },
    dark:  { p: '#FB923C', onP: '#2E1004', pc: '#5C2109', onPc: '#FED7AA', glow: 'rgba(251,146,60,0.24)' }
  },
  monochrome: {
    name: '极简墨',
    swatch: '#18181B',
    light: { p: '#18181B', onP: '#FFFFFF', pc: '#E4E4E7', onPc: '#18181B', glow: 'rgba(24,24,27,0.16)' },
    dark:  { p: '#F4F4F5', onP: '#111215', pc: '#2E3038', onPc: '#F4F4F5', glow: 'rgba(244,244,245,0.16)' }
  }
};
const DYNAMIC_SIM = {
  name: '系统壁纸取色',
  light: { p: '#2B6CB0', onP: '#FFFFFF', pc: '#DCEBFA', onPc: '#1A365D', glow: 'rgba(43,108,176,0.22)' },
  dark:  { p: '#90CDF4', onP: '#0D253D', pc: '#1A365D', onPc: '#DCEBFA', glow: 'rgba(144,205,244,0.22)' }
};

const COVER_GRADIENTS = [
  'linear-gradient(135deg, #FF5E62 0%, #FF9966 100%)',
  'linear-gradient(135deg, #4FACFE 0%, #00F2FE 100%)',
  'linear-gradient(135deg, #667EEA 0%, #764BA2 100%)',
  'linear-gradient(135deg, #43E97B 0%, #38F9D7 100%)',
  'linear-gradient(135deg, #FA709A 0%, #FEE140 100%)',
  'linear-gradient(135deg, #30CFD0 0%, #330867 100%)'
];

// 同一曲目在列表、收藏分组和唱片中使用相同的占位图。已有封面保留原有绘制。
const placeholderSlots = ['a', 'b', 'c', 'a', 'c', 'b'];
export function trackPlaceholder(track) {
  const index = track.grad % COVER_GRADIENTS.length;
  const gradient = COVER_GRADIENTS[index];
  return track.demoCover ? gradient : `var(--placeholder-${placeholderSlots[index]}, ${gradient})`;
}

// 使用本地几何纹理区分歌单，列表、详情与共享转场使用同一张封面。
const playlistArt = [
  'linear-gradient(158deg,transparent 62%,#262548 62%),linear-gradient(205deg,transparent 62%,#504670 62%),radial-gradient(circle at 67% 43%,#fff0c6 0 12%,transparent 12.6%),linear-gradient(#433973,#ed8999 62%,#ffbf86)',
  'repeating-linear-gradient(0deg,transparent 0 4%,#30215b66 4% 5%) bottom/100% 38% no-repeat,radial-gradient(circle at 50% 57%,#ffb485 0 29%,transparent 30%),linear-gradient(135deg,#132852,#995aa2 56%,#fc7891)',
  'linear-gradient(155deg,transparent 65%,#294868 65%),linear-gradient(210deg,transparent 56%,#557aa0 56%),radial-gradient(circle at 34% 38%,#fff7d4 0 13%,transparent 14%),linear-gradient(160deg,#63a1c3,#e1e9dc 62%,#acc8d7)',
  'linear-gradient(145deg,transparent 60%,#183e36 60%),linear-gradient(215deg,transparent 58%,#477058 58%),radial-gradient(circle at 35% 40%,#fff1bc 0 13%,transparent 14%),linear-gradient(#8ebfbb,#ffe3a3)',
  'repeating-linear-gradient(120deg,#fc7345 0 3%,transparent 3% 10%) center/60% 60% no-repeat,linear-gradient(145deg,#17192e,#54304e)',
  'radial-gradient(circle,#261f2c 2%,#e89e5d 3% 14%,transparent 15%),repeating-radial-gradient(circle,#291d27 0 3%,#44333c 3% 4%) center/80% 80% no-repeat,linear-gradient(135deg,#952b32,#e87350)',
  'radial-gradient(circle at 64% 52%,#522d24 0 18%,#fbddb4 19% 24%,transparent 25%),linear-gradient(65deg,#935c42 50%,#d49b64 50%)',
  'repeating-conic-gradient(from 20deg at 40% 62%,#f4d5a7 0 6deg,transparent 6deg 20deg),linear-gradient(#29324c,#a53835)'
];
const PLAYLISTS = [
  { id: '1', name: '华语精选：深夜单曲循环的温柔时光', author: '云音乐官方', playCount: '128.5万', desc: '收录近十年最耐听的华语抒情与民谣佳作，从吉他轻扫到弦乐渐起，适合深夜戴上耳机静静聆听。每一首歌都藏着一段不愿轻易忘却的心事与晚风，陪你在安静的城市灯火里慢慢沉淀情绪。无论你正走在回家的路上，还是在窗前发呆小憩，这一份歌单都能把喧嚣温柔隔绝在门外，让熟悉的旋律陪你安然入眠。从旧日磁带里飘出的温暖吉他，到如今耳机里细腻克制的人声呼吸，我们反复打磨每一首曲目的衔接顺序：前段以轻盈舒缓的木吉他与钢琴开场，帮你卸下一整天的疲惫；中段融入几首极具画面感的现场 Live 与电影插曲，让思绪随着副歌层层铺开；尾声则回归极简民谣与低吟浅唱，像一盏留在床头的暖黄色小夜灯。愿你在每一个微凉的夜晚，都能在这些旋律里找到一点笃定、一点松弛，和一份只属于自己的安静陪伴。', grad: 0 },
  { id: '2', name: 'City Pop 霓虹都市漫游指南', author: '复古电台', playCount: '86.2万', desc: '80年代都市浪漫律动，穿行在霓虹与晚风之间。', grad: 1 },
  { id: '3', name: '沉浸工作学习 · 纯音乐白噪音', author: '专注空间', playCount: '245.0万', desc: '无歌词干扰的轻钢琴与氛围电子，提升专注力。', grad: 2 },
  { id: '4', name: '周末露营：阳光微风与吉他弹唱', author: '独立音乐人', playCount: '42.8万', desc: '把城市喧嚣留在身后，听一首属于户外的轻快旋律。', grad: 3 },
  { id: '5', name: '节奏感拉满！夜跑燃脂 130BPM', author: '运动频道', playCount: '93.1万', desc: '稳定鼓点配合高能副歌，陪你跑完最后三公里。', grad: 4 },
  { id: '6', name: '经典港乐记忆：黄金年代金曲集', author: '时光唱片', playCount: '310.4万', desc: '跨越时代的粤语经典，每一句前奏都是回忆。', grad: 5 },
  { id: '7', name: '午后咖啡馆 · 爵士与 Bossa Nova', author: '慢生活电台', playCount: '55.3万', desc: '慵懒的爵士吉他与钢琴小品，陪你度过惬意午后。', grad: 1 },
  { id: '8', name: '华语摇滚现场 Live 精选辑', author: '现场之声', playCount: '112.0万', desc: '全场大合唱的热血瞬间，重温舞台与灯海。', grad: 4 }
];

const TRACKS = [
  { id: 't1', name: '晴天 (Live)', artist: '周杰伦', artistIds: ['ar_jay'], album: '依然范特西', albumId: 'al_fantasy_live', releaseDate: '2006-09-05', quality: 'SQ', duration: '04:29', grad: 0, platform: '网易云音乐' },
  { id: 't2', name: '兰亭序', artist: '周杰伦', artistIds: ['ar_jay'], album: '魔杰座', albumId: 'al_capricorn', releaseDate: '2008-10-15', quality: '24bit', duration: '04:13', grad: 2, platform: 'QQ音乐' },
  { id: 't3', name: '红豆', artist: '王菲', artistIds: ['ar_faye'], album: '唱游', albumId: 'al_changyou', releaseDate: '1998-10-02', quality: 'SQ', duration: '04:19', grad: 4, platform: '酷我音乐' },
  { id: 't4', name: '富士山下', artist: '陈奕迅', artistIds: ['ar_eason'], album: 'What\'s Going On...?', albumId: 'al_wgo', releaseDate: '2006-11-23', quality: 'HQ', duration: '04:19', grad: 5, platform: '酷狗音乐' },
  { id: 't5', name: '起风了', artist: '买辣椒也用券', artistIds: ['ar_chili'], album: '起风了', albumId: 'al_wind', releaseDate: '2018-12-03', quality: 'SQ', duration: '05:25', grad: 1, platform: '网易云音乐' },
  { id: 't6', name: '夜空中最亮的星', artist: '逃跑计划', artistIds: ['ar_escape'], album: '世界', albumId: 'al_world', releaseDate: '2011-04-08', quality: 'HQ', duration: '04:12', grad: 3, platform: 'QQ音乐' }
];

/* 搜索分页演示曲目（3页：8 + 8 + 6 = 22首） */
const SEARCH_DEMO_TRACKS = [
  ...TRACKS,
  { id: 'st7', name: '七里香', artist: '周杰伦', artistIds: ['ar_jay'], album: '七里香', albumId: 'al_qilixiang', releaseDate: '2004-08-03', quality: 'SQ', duration: '04:59', grad: 1, platform: '网易云音乐' },
  { id: 'st8', name: '稻香', artist: '周杰伦', artistIds: ['ar_jay'], album: '魔杰座', albumId: 'al_capricorn', releaseDate: '2008-10-15', quality: '24bit', duration: '03:43', grad: 3, platform: 'QQ音乐' },
  { id: 'st9', name: '青花瓷', artist: '周杰伦', artistIds: ['ar_jay'], album: '我很忙', albumId: 'al_busy', releaseDate: '2007-11-02', quality: 'SQ', duration: '03:59', grad: 5, platform: '酷我音乐' },
  { id: 'st10', name: '夜曲', artist: '周杰伦', artistIds: ['ar_jay'], album: '十一月的萧邦', albumId: 'al_chopin', releaseDate: '2005-11-01', quality: 'SQ', duration: '03:46', grad: 0, platform: '网易云音乐' },
  { id: 'st11', name: '搁浅', artist: '周杰伦', artistIds: ['ar_jay'], album: '七里香', albumId: 'al_qilixiang', releaseDate: '2004-08-03', quality: 'HQ', duration: '04:00', grad: 2, platform: '酷狗音乐' },
  { id: 'st12', name: '一路向北', artist: '周杰伦', artistIds: ['ar_jay'], album: '头文字D', albumId: 'al_initiald', releaseDate: '2005-06-23', quality: 'SQ', duration: '04:55', grad: 4, platform: 'QQ音乐' },
  { id: 'st13', name: '枫', artist: '周杰伦', artistIds: ['ar_jay'], album: '十一月的萧邦', albumId: 'al_chopin', releaseDate: '2005-11-01', quality: '24bit', duration: '04:35', grad: 1, platform: '咪咕音乐' },
  { id: 'st14', name: '珊瑚海', artist: '周杰伦 / 梁心颐', artistIds: ['ar_jay', 'ar_lara'], album: '十一月的萧邦', albumId: 'al_chopin', releaseDate: '2005-11-01', quality: 'SQ', duration: '04:14', grad: 3, platform: '网易云音乐' },
  { id: 'st15', name: '简单爱', artist: '周杰伦', artistIds: ['ar_jay'], album: '范特西', albumId: 'al_fantasy', releaseDate: '2001-09-14', quality: 'HQ', duration: '04:31', grad: 5, platform: '酷我音乐' },
  { id: 'st16', name: '告白气球', artist: '周杰伦', artistIds: ['ar_jay'], album: '周杰伦的床边故事', albumId: 'al_bedtime', releaseDate: '2016-06-24', quality: 'SQ', duration: '03:35', grad: 0, platform: 'QQ音乐' },
  { id: 'st17', name: '花海', artist: '周杰伦', artistIds: ['ar_jay'], album: '魔杰座', albumId: 'al_capricorn', releaseDate: '2008-10-15', quality: 'SQ', duration: '04:24', grad: 2, platform: '网易云音乐' },
  { id: 'st18', name: '说好的幸福呢', artist: '周杰伦', artistIds: ['ar_jay'], album: '魔杰座', albumId: 'al_capricorn', releaseDate: '2008-10-15', quality: 'HQ', duration: '04:16', grad: 4, platform: '酷狗音乐' },
  { id: 'st19', name: '最长的电影', artist: '周杰伦', artistIds: ['ar_jay'], album: '我很忙', albumId: 'al_busy', releaseDate: '2007-11-02', quality: 'SQ', duration: '03:55', grad: 1, platform: '汽水音乐' },
  { id: 'st20', name: '蒲公英的约定', artist: '周杰伦', artistIds: ['ar_jay'], album: '我很忙', albumId: 'al_busy', releaseDate: '2007-11-02', quality: '24bit', duration: '04:07', grad: 3, platform: 'QQ音乐' },
  { id: 'st21', name: '发如雪', artist: '周杰伦', artistIds: ['ar_jay'], album: '十一月的萧邦', albumId: 'al_chopin', releaseDate: '2005-11-01', quality: 'SQ', duration: '04:59', grad: 5, platform: '网易云音乐' },
  { id: 'st22', name: '彩虹', artist: '周杰伦', artistIds: ['ar_jay'], album: '我很忙', albumId: 'al_busy', releaseDate: '2007-11-02', quality: 'HQ', duration: '04:23', grad: 0, platform: '酷我音乐' },
  { id: 'st23', name: '千里之外', artist: '周杰伦 / 费玉清', artistIds: ['ar_jay', 'ar_fei'], album: '依然范特西', albumId: 'al_fantasy_live', releaseDate: '2006-09-05', quality: '24bit', duration: '04:16', grad: 1, platform: 'QQ音乐' },
  { id: 'st24', name: '因为爱情', artist: '陈奕迅 / 王菲', artistIds: ['ar_eason', 'ar_faye'], album: 'Stranger Under My Skin', albumId: 'al_stranger', releaseDate: '2011-02-22', quality: 'HQ', duration: '03:38', grad: 4, platform: '酷我音乐' }
];

// 精修图演示数据独立于皮肤，换肤不改变任何业务封面。
if (new URLSearchParams(location.search).get('demoArt') === '1') {
  const examples = [
    ['新春序曲 · 喜气洋洋', '听见年味', '328.6万'],
    ['烟火里的华语金曲', '时光唱片', '186.2万'],
    ['国风雅韵 · 春山可望', '山水之间', '92.7万'],
    ['回家路上的民谣', '晚风电台', '76.5万'],
    ['灯火人间', '年夜电台', '128.5万'],
    ['红梅映雪', '冬日来信', '86.2万'],
  ];
  examples.forEach(([name, author, playCount], i) => {
    playlistArt[i] = 'url(./demo-art/' + i + '.webp) center/cover';
    Object.assign(PLAYLISTS[i], { name, author, playCount, desc:name + ' · ' + author });
  });
}

// 曲目图片与主题无关。保留未配图曲目，demoArt=0 可单独检查整组缺图回退。
if (new URLSearchParams(location.search).get('demoArt') !== '0') {
  const covers = ['guitar', 2, 5, 1, 3, 4];
  TRACKS.slice(0, covers.length).forEach((track, i) => {
    const name = covers[i];
    const coverSrc = './demo-art/' + name + '.webp';
    Object.assign(track, { coverSrc, demoCover:'url("' + coverSrc + '") center/cover' });
  });
}

/* 搜索分页演示歌单（3页：8 + 8 + 4 = 20个） */
const SEARCH_DEMO_PLAYLISTS = [
  { id: 'sp1', name: '周杰伦全专经典 · 从范特西到床边故事', author: '华语时光机', trackCount: 68, playCount: '382.4万', desc: '按年代梳理的周杰伦必听代表作，一听就回到学生时代。', grad: 0, platform: '网易云音乐' },
  { id: 'sp2', name: '青春里的前奏杀：周杰伦冷门神曲合集', author: '晴天收藏家', trackCount: 42, playCount: '126.8万', desc: '除了主打歌，那些藏在专辑深处的温柔旋律同样耐听。', grad: 2, platform: 'QQ音乐' },
  { id: 'sp3', name: '演唱会大合唱现场：地表最强精选', author: '现场音乐社', trackCount: 35, playCount: '214.0万', desc: '收录多场经典 Live 曲目，闭上眼仿佛置身荧光海。', grad: 4, platform: '酷我音乐' },
  { id: 'sp4', name: '雨天自习室 · 华语抒情钢琴与慢歌', author: '安静听歌', trackCount: 54, playCount: '94.6万', desc: '适合窗外下着小雨的傍晚，安安静静写字看书。', grad: 1, platform: '网易云音乐' },
  { id: 'sp5', name: '华语千禧年 R&B 与中国风图鉴', author: '复古频道', trackCount: 48, playCount: '158.2万', desc: '青花瓷、兰亭序、发如雪与同时代华语 R&B 经典。', grad: 5, platform: 'QQ音乐' },
  { id: 'sp6', name: '开车必听：高速不犯困的华语金曲', author: '公路电台', trackCount: 60, playCount: '267.9万', desc: '一路向北与轻快节奏陪伴每一次长途出发。', grad: 3, platform: '酷狗音乐' },
  { id: 'sp7', name: '华语精选：深夜单曲循环的温柔时光', author: '云音乐官方', trackCount: 50, playCount: '128.5万', desc: '收录近十年最耐听的华语抒情与民谣佳作，适合深夜静静聆听。', grad: 0, platform: '网易云音乐' },
  { id: 'sp8', name: 'KTV 必点排行榜 · 90 后青春回忆录', author: '麦霸研究所', trackCount: 72, playCount: '412.1万', desc: '前奏一响就能全场跟唱的华语黄金年代曲目。', grad: 2, platform: '咪咕音乐' },
  { id: 'sp9', name: '周氏情歌全收录：那些没说完的遗憾', author: '旧磁带商店', trackCount: 39, playCount: '88.3万', desc: '搁浅、枫、最长的电影，把温柔留给夜晚。', grad: 4, platform: 'QQ音乐' },
  { id: 'sp10', name: '校园广播站常驻歌单（2001-2012）', author: '午休放映室', trackCount: 46, playCount: '175.4万', desc: '放学铃声后的操场晚风与 mp3 里的熟悉旋律。', grad: 1, platform: '网易云音乐' },
  { id: 'sp11', name: '纯音乐改编：钢琴版华语经典集', author: '琴键微光', trackCount: 31, playCount: '63.9万', desc: '无伴奏轻钢琴重新演绎的华语名曲，工作学习不打扰。', grad: 3, platform: '酷我音乐' },
  { id: 'sp12', name: '夏日冰汽水：轻快吉他与甜歌合集', author: '汽水气泡', trackCount: 44, playCount: '109.7万', desc: '简单爱、告白气球与清爽明快的夏日节奏。', grad: 5, platform: '汽水音乐' },
  { id: 'sp13', name: '影视原声里的青春记忆', author: '银幕留声机', trackCount: 36, playCount: '142.0万', desc: '不能说的秘密、头文字D 等经典电影配乐与主题曲。', grad: 0, platform: 'QQ音乐' },
  { id: 'sp14', name: '深夜漫步 · 城市霓虹与慢节奏', author: '夜行漫游', trackCount: 52, playCount: '77.5万', desc: '戴上降噪耳机，在夜色里慢慢走完回家的路。', grad: 2, platform: '网易云音乐' },
  { id: 'sp15', name: '无损音质试音碟：人声与弦乐精选', author: 'Hi-Res 实验室', trackCount: 28, playCount: '91.2万', desc: '挑出编曲层次细腻、弦乐通透的代表作品。', grad: 4, platform: '酷狗音乐' },
  { id: 'sp16', name: '周末咖啡馆 · 温柔华语轻弹唱', author: '慢生活电台', trackCount: 41, playCount: '55.3万', desc: '一杯手冲和一下午不被打扰的好歌。', grad: 1, platform: '网易云音乐' },
  { id: 'sp17', name: '方文山词作精选：字里行间的画面感', author: '词曲档案馆', trackCount: 45, playCount: '198.6万', desc: '从七里香到烟花易冷，每一句歌词都是一幅画。', grad: 3, platform: 'QQ音乐' },
  { id: 'sp18', name: '运动慢跑 115BPM 华语节奏榜', author: '运动频道', trackCount: 38, playCount: '84.1万', desc: '轻松不累的步频歌单，陪你完成五公里。', grad: 5, platform: '咪咕音乐' },
  { id: 'sp19', name: '华语对唱情歌：双人合唱精选', author: '心动频率', trackCount: 33, playCount: '116.4万', desc: '珊瑚海、屋顶等经典男女对唱曲目合集。', grad: 0, platform: '酷我音乐' },
  { id: 'sp20', name: '睡前助眠 · 轻柔吉他与低吟浅唱', author: '晚安电台', trackCount: 29, playCount: '69.8万', desc: '把音量调低一点，伴随温暖旋律安心入睡。', grad: 2, platform: '汽水音乐' }
];

PLAYLISTS[6].grad = 6;
PLAYLISTS[7].grad = 7;
PLAYLISTS.push(...SEARCH_DEMO_PLAYLISTS.filter(p => !PLAYLISTS.some(item => item.name === p.name)));

const LOCAL_TRACKS = [
  {
    id: 'loc1',
    name: '富士山下 (24bit 母带)',
    artist: '陈奕迅',
    artistIds: ['ar_eason'],
    album: 'What\'s Going On...?',
    albumId: 'al_wgo',
    quality: 'SQ',
    duration: '04:19',
    durationSec: 259,
    grad: 5,
    platform: '本地',
    isLocal: true,
    sourceType: 'mediastore',
    folder: '/Music/无损收藏',
    fileName: '陈奕迅 - 富士山下 (24bit).flac',
    fileSize: '42.8 MB',
    sizeBytes: 44879052,
    format: 'FLAC · 24bit/96kHz',
    hasSidecarLyric: true,
    embeddedLyric: false,
    addedAt: 1735450000,
  },
  {
    id: 'loc2',
    name: '七里香 (CD 无损抓轨)',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    album: '七里香',
    albumId: 'al_qilixiang',
    quality: 'SQ',
    duration: '04:59',
    durationSec: 299,
    grad: 1,
    platform: '本地',
    isLocal: true,
    sourceType: 'mediastore',
    folder: '/Music/无损收藏',
    fileName: '周杰伦 - 七里香.flac',
    fileSize: '34.6 MB',
    sizeBytes: 36280729,
    format: 'FLAC · 16bit/44.1kHz',
    hasSidecarLyric: true,
    embeddedLyric: true,
    addedAt: 1735440000,
  },
  {
    id: 'loc3',
    name: '红豆 (1998 珍藏版)',
    artist: '王菲',
    artistIds: ['ar_faye'],
    album: '唱游',
    albumId: 'al_changyou',
    quality: 'SQ',
    duration: '04:19',
    durationSec: 259,
    grad: 4,
    platform: '本地',
    isLocal: true,
    sourceType: 'mediastore',
    folder: '/Music/经典粤语',
    fileName: '王菲 - 红豆.wav',
    fileSize: '45.1 MB',
    sizeBytes: 47290777,
    format: 'WAV · 16bit/44.1kHz',
    hasSidecarLyric: false,
    embeddedLyric: true,
    addedAt: 1735430000,
  },
  {
    id: 'loc4',
    name: '晴天 (Live 现场版)',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    album: '依然范特西',
    albumId: 'al_fantasy_live',
    quality: '320K',
    duration: '04:29',
    durationSec: 269,
    grad: 0,
    platform: '本地',
    isLocal: true,
    sourceType: 'saf',
    folder: '/Download/CloudMusic',
    fileName: '周杰伦 - 晴天 (Live).mp3',
    fileSize: '10.4 MB',
    sizeBytes: 10905190,
    format: 'MP3 · 320kbps',
    hasSidecarLyric: true,
    embeddedLyric: true,
    addedAt: 1735420000,
  },
  {
    id: 'loc5',
    name: '起风了 (钢琴伴奏)',
    artist: '买辣椒也用券',
    artistIds: ['ar_chili'],
    album: '起风了',
    albumId: 'al_wind',
    quality: 'HQ',
    duration: '05:25',
    durationSec: 325,
    grad: 2,
    platform: '本地',
    isLocal: true,
    sourceType: 'saf',
    folder: '/Download/CloudMusic',
    fileName: '买辣椒也用券 - 起风了.m4a',
    fileSize: '9.2 MB',
    sizeBytes: 9646899,
    format: 'AAC/M4A · 256kbps',
    hasSidecarLyric: false,
    embeddedLyric: false,
    addedAt: 1735410000,
  },
  {
    id: 'loc6',
    name: '夜空中最亮的星',
    artist: '逃跑计划',
    artistIds: ['ar_escape'],
    album: '世界',
    albumId: 'al_world',
    quality: 'SQ',
    duration: '04:12',
    durationSec: 252,
    grad: 3,
    platform: '本地',
    isLocal: true,
    sourceType: 'saf',
    folder: '/Download/CloudMusic',
    fileName: '逃跑计划 - 夜空中最亮的星.flac',
    fileSize: '28.5 MB',
    sizeBytes: 29884416,
    format: 'FLAC · 16bit/44.1kHz',
    hasSidecarLyric: true,
    embeddedLyric: false,
    addedAt: 1735400000,
  },
  {
    id: 'loc7',
    name: '珊瑚海',
    artist: '周杰伦 / 梁心颐',
    artistIds: ['ar_jay', 'ar_lara'],
    album: '十一月的萧邦',
    albumId: 'al_chopin',
    quality: 'SQ',
    duration: '04:14',
    durationSec: 254,
    grad: 3,
    platform: '本地',
    isLocal: true,
    sourceType: 'mediastore',
    folder: '/Music/无损收藏',
    fileName: '周杰伦_梁心颐 - 珊瑚海.flac',
    fileSize: '31.0 MB',
    sizeBytes: 32505856,
    format: 'FLAC · 16bit/44.1kHz',
    hasSidecarLyric: false,
    embeddedLyric: true,
    addedAt: 1735390000,
  },
  {
    id: 'loc8',
    name: '海阔天空 (1993 原版)',
    artist: 'Beyond',
    artistIds: ['ar_beyond'],
    album: '乐与怒',
    albumId: 'al_beyond_rock',
    quality: 'SQ',
    duration: '05:24',
    durationSec: 324,
    grad: 5,
    platform: '本地',
    isLocal: true,
    sourceType: 'mediastore',
    folder: '/Music/经典粤语',
    fileName: 'Beyond - 海阔天空.flac',
    fileSize: '37.8 MB',
    sizeBytes: 39636172,
    format: 'FLAC · 16bit/44.1kHz',
    hasSidecarLyric: true,
    embeddedLyric: true,
    addedAt: 1735380000,
    missingDemo: true,
  },
];

function findTrackById(id) {
  return TRACKS.find(t => t.id === id)
    || SEARCH_DEMO_TRACKS.find(t => t.id === id)
    || LOCAL_TRACKS.find(t => t.id === id)
    || TRACKS[0];
}

const DISCOVER_PLATFORMS = ['网易云音乐', 'QQ音乐', '酷狗音乐', '酷我音乐', '咪咕音乐', '汽水音乐'];

const PLATFORM_ALIAS_MAP = {
  '酷我音乐': '小蜗音乐',
  '网易云音乐': '小云音乐',
  'QQ音乐': '小企音乐',
  '酷狗音乐': '小枸音乐',
  '咪咕音乐': '小咪音乐',
  '汽水音乐': '小汽音乐'
};

const PLATFORM_COMPACT_ALIAS_MAP = {
  '酷我音乐': '蜗',
  '小蜗音乐': '蜗',
  '网易云音乐': '云',
  '小云音乐': '云',
  'QQ音乐': '企',
  '小企音乐': '企',
  '酷狗音乐': '枸',
  '小枸音乐': '枸',
  '咪咕音乐': '咪',
  '小咪音乐': '咪',
  '汽水音乐': '汽',
  '小汽音乐': '汽',
  '本地': '本'
};

const PLATFORM_COMPACT_ORIGINAL_MAP = {
  '酷我音乐': '我',
  '小蜗音乐': '我',
  '网易云音乐': '网',
  '小云音乐': '网',
  'QQ音乐': 'Q',
  '小企音乐': 'Q',
  '酷狗音乐': '狗',
  '小枸音乐': '狗',
  '咪咕音乐': '咪',
  '小咪音乐': '咪',
  '汽水音乐': '汽',
  '小汽音乐': '汽',
  '本地': '本'
};

function getPlatformDisplayName(name) {
  if (globalThis.state?.showOriginalPlatformName) return name;
  return PLATFORM_ALIAS_MAP[name] || name;
}

function getPlatformCompactChar(name) {
  if (!name) return '';
  const map = globalThis.state?.showOriginalPlatformName
    ? PLATFORM_COMPACT_ORIGINAL_MAP
    : PLATFORM_COMPACT_ALIAS_MAP;
  return map[name] || name.charAt(0);
}

const PLATFORM_DISCOVER_CONFIG = {
  '网易云音乐': {
    sorts: [{ id: 'hot', name: '最热' }, { id: 'new', name: '最新' }],
    hotTags: ['华语', '流行', '说唱', '民谣', '电子', '轻音乐', 'ACG'],
    tagGroups: [
      { name: '语种', tags: ['华语', '欧美', '日语', '韩语', '粤语'] },
      { name: '风格', tags: ['流行', '摇滚', '民谣', '电子', '说唱', '轻音乐', '古风'] },
      { name: '场景', tags: ['清晨', '夜晚', '学习', '工作', '运动', '驾车'] }
    ],
    boards: [
      { id: 'wy_3778678', name: '热歌榜', updated: '每周四更新 · 200首' },
      { id: 'wy_19723756', name: '飙升榜', updated: '每日更新 · 100首' },
      { id: 'wy_3779629', name: '新歌榜', updated: '每日更新 · 100首' },
      { id: 'wy_2884035', name: '原创榜', updated: '每周四更新 · 100首' },
      // 仅用于密集榜单的本地演示，不对应平台接口或真实榜单编号。
      ...[
        ['综合', ['人气榜', '收藏榜']],
        ['地区与语种', ['华语榜', '欧美榜', '日韩榜', '粤语榜', '日语新歌榜', '韩语新歌榜']],
        ['音乐风格', ['说唱榜', '摇滚榜', '民谣榜', '电子榜', '国风榜', '轻音乐榜', '爵士榜', '古典榜', '独立音乐榜']],
        ['主题与场景', ['影视原声榜', '游戏音乐榜', '动漫音乐榜', '运动热歌榜', '经典老歌榜', '车载音乐热播榜']]
      ].flatMap(([group, names], i) => names.map((name, j) => ({
        id: `demo_wy_${i}_${j}`, group, name, updated: '每周更新 · 100首'
      })))
    ]
  },
  'QQ音乐': {
    sorts: [{ id: 'hot', name: '最热' }, { id: 'new', name: '最新' }],
    hotTags: ['流行', '国语', '经典', 'KTV热歌', '治愈', '车载'],
    tagGroups: [
      { name: '语种', tags: ['国语', '粤语', '英语', '韩语', '日语'] },
      { name: '流派', tags: ['流行', 'R&B', 'Hip-Hop', '摇滚', '民谣', '电音'] },
      { name: '心情', tags: ['伤感', '安静', '快乐', '治愈', '励志'] }
    ],
    boards: [
      { id: 'tx_26', name: '热歌榜', updated: '每日更新 · 300首' },
      { id: 'tx_27', name: '新歌榜', updated: '每日更新 · 100首' },
      { id: 'tx_62', name: '飙升榜', updated: '每日更新 · 100首' },
      { id: 'tx_4', name: '流行指数榜', updated: '每日更新 · 100首' },
      { id: 'tx_3', name: '欧美榜', updated: '每周四更新 · 100首' }
    ]
  },
  '酷狗音乐': {
    sorts: [
      { id: 'recommend', name: '推荐' },
      { id: 'hot', name: '最热' },
      { id: 'new', name: '最新' },
      { id: 'hot_collect', name: '热藏' },
      { id: 'soar', name: '飙升' }
    ],
    hotTags: ['DJ', '网络红歌', '经典老歌', '伤感', '广场舞', '粤语'],
    tagGroups: [
      { name: '热门分类', tags: ['网络红歌', 'DJ热舞', '经典老歌', '伤感情歌', '车载音乐'] },
      { name: '语种', tags: ['华语', '粤语', '欧美', '日韩'] },
      { name: '风格', tags: ['流行', '摇滚', '民谣', '古风', 'ACG'] }
    ],
    boards: [
      { id: 'kg_6666', name: '小枸飙升榜', updated: '每日更新 · 100首' },
      { id: 'kg_8888', name: '小枸TOP500', updated: '每日更新 · 500首' },
      { id: 'kg_23784', name: '网络红歌榜', updated: '每周更新 · 100首' },
      { id: 'kg_24971', name: 'DJ热歌榜', updated: '每周更新 · 100首' },
      { id: 'kg_31308', name: '华语新歌榜', updated: '每日更新 · 100首' }
    ]
  },
  '酷我音乐': {
    sorts: [{ id: 'new', name: '最新' }, { id: 'hot', name: '最热' }],
    hotTags: ['抖音', '古风', 'DJ', '伤感', '经典', '轻音乐'],
    tagGroups: [
      { name: '主题', tags: ['抖音热歌', '经典老歌', '影视金曲', '网红新歌'] },
      { name: '场景', tags: ['睡前', '运动', '开车', '咖啡馆'] }
    ],
    boards: [
      { id: 'kw_16', name: '酷我热歌榜', updated: '每日更新 · 200首' },
      { id: 'kw_17', name: '酷我新歌榜', updated: '每日更新 · 100首' },
      { id: 'kw_93', name: '酷我飙升榜', updated: '每日更新 · 100首' },
      { id: 'kw_145', name: '会员畅听榜', updated: '每周更新 · 100首' }
    ]
  },
  '咪咕音乐': {
    sorts: [{ id: 'recommend', name: '推荐' }, { id: 'new', name: '最新' }],
    hotTags: ['国风', '怀旧', '铃声热歌', '治愈', '跑步'],
    tagGroups: [
      { name: '推荐标签', tags: ['精选集', '影视原声', '国风', '校园', '怀旧'] },
      { name: '语种', tags: ['华语', '欧美', '日韩'] }
    ],
    boards: [
      { id: 'mg_27553319', name: '尖叫热歌榜', updated: '每日更新 · 100首' },
      { id: 'mg_27553408', name: '尖叫新歌榜', updated: '每日更新 · 100首' },
      { id: 'mg_27553539', name: '尖叫原创榜', updated: '每周更新 · 100首' },
      { id: 'mg_23603703', name: '内地榜', updated: '每周更新 · 100首' }
    ]
  },
  '汽水音乐': {
    sorts: [{ id: 'recommend', name: '推荐' }],
    hotTags: ['抖音热曲', 'R&B', 'CityPop', '氛围感', '深夜'],
    tagGroups: [
      { name: '氛围风格', tags: ['抖音热曲', 'R&B', 'CityPop', 'Indie', '电子'] },
      { name: '情绪', tags: ['深夜', 'chill', '微醺', '通勤'] }
    ],
    boards: [
      { id: 'qs_hot', name: '汽水热歌榜', updated: '每日更新 · 100首' },
      { id: 'qs_new', name: '汽水新歌榜', updated: '每日更新 · 100首' },
      { id: 'qs_douyin', name: '抖音热歌榜', updated: '实时更新 · 100首' }
    ]
  }
};

const SOURCES = [
  { id: 's1', name: 'LX 社区聚合音源 v2.4', version: 'v2.4.0', author: 'Community', active: true, caps: ['WY · 24bit', 'KW · SQ'] },
  { id: 's2', name: '备用无损测试脚本', version: 'v1.1.2', author: 'LocalTest', active: false, caps: ['KW · HQ'] }
];

const CACHE_LIMITS = ['关闭', '256 MB', '512 MB', '1 GB', '2 GB', '不限'];
const WEBDAV_RESTORE_MODES = [
  ['合并恢复', '保留本地数据，并将云端收藏与历史记录去重合并'],
  ['覆盖恢复', '以云端备份完全替换本地收藏、历史与偏好设置']
];

// 许可协议文案草案：与 docs/COMPLIANCE.md 附录保持一致，待确认后再同步 Compose。
const AGREEMENT_META = { version: 'v1.1', updated: '2026-12-18' };
const AGREEMENT_SECTIONS = [
  {
    title: '一、软件性质与能力边界',
    items: [
      'XMusic 是开源、免费、非商业的个人学习交流工具，采用“空壳播放器”模式。',
      '本软件不内置、不提供、不存储、不分发任何音频内容或音源接口。',
      '音频解析能力来自您自行导入的第三方 JS 脚本；本软件仅提供脚本沙箱与本地播放能力。',
      '本软件与任何音乐平台均无关联，未获得任何平台的授权或认可。'
    ]
  },
  {
    title: '二、数据来源与合法性',
    items: [
      '歌单、排行榜、搜索、歌词等元数据来自公开接口，仅用于展示与检索。',
      '实际播放地址由第三方脚本返回，其合法性、可用性与安全性由脚本提供者及使用者自行负责。',
      '您应确保导入的脚本及使用行为符合所在地法律法规和平台服务条款。'
    ]
  },
  {
    title: '三、版权保护与 24 小时清除义务',
    items: [
      '本软件不支持也不鼓励任何侵犯版权的内容获取、下载、保存或传播行为。',
      '通过本软件播放产生的临时音频缓存可能涉及版权数据，<strong>使用者务必在 24 小时内清除</strong>。',
      '您可以在“设置 → 本地音频缓存”中随时手动清空全部缓存；本软件不提供下载或导出功能。',
      '请勿使用本软件下载、复制或向他人传播未经授权的内容。'
    ]
  },
  {
    title: '四、使用限制',
    items: [
      '仅限个人学习、研究与技术交流，禁止任何形式的商业使用。',
      '禁止绕过付费、批量抓取、传播盗版或其他违法、侵权用途。',
      '因违反上述限制产生的全部责任由使用者自行承担。'
    ]
  },
  {
    title: '五、免责声明',
    items: [
      '本软件按“现状”提供，不对可用性、稳定性、适用性作出任何明示或暗示担保。',
      '因使用本软件或第三方脚本导致的直接或间接损失、纠纷或法律责任，作者与贡献者不承担责任。',
      '权利人如认为相关内容侵权，可通过仓库 Issue 联系，我们将及时处理。'
    ]
  },
  {
    title: '六、隐私与本地数据',
    items: [
      '偏好、收藏、试听记录与播放进度默认仅保存在本地，本软件不会上传您的歌单或个人隐私内容。',
      '为排查闪退与提升稳定性，在您同意本协议后，本软件会接入第三方崩溃分析服务（Sentry SDK，运营主体：Functional Software, Inc.），仅在发生异常或崩溃时上报脱敏后的崩溃堆栈、运行轨迹、设备型号、系统版本、应用版本及匿名安装标识，不采集 IMEI、定位、通讯录等敏感个人信息；当您主动通过应用内“意见反馈”提交问题时，您填写的反馈内容、可选联系方式及（若您勾选附带的）脱敏运行日志亦将通过该服务送达，仅用于问题排查与产品改进。',
      'WebDAV 同步由您自行配置，数据直接传输至您指定的服务器。',
      '卸载应用或清除应用数据后，本地数据将被删除且无法恢复。'
    ]
  },
  {
    title: '七、协议更新',
    items: [
      '我们可能根据法律法规或产品变化更新本协议，并在应用内展示更新内容。',
      '更新后继续使用本软件，即视为您接受更新后的协议；如不同意，请停止使用并退出应用。'
    ]
  }
];

function agreementDocumentHtml() {
  return `
    <div class="agreement-tags">
      <span class="agreement-tag">空壳播放器</span>
      <span class="agreement-tag">无内置音源</span>
      <span class="agreement-tag">用户 24 小时内清除</span>
      <span class="agreement-tag">仅限学习交流</span>
    </div>
    <p class="agreement-paragraph">欢迎使用 XMusic（以下简称“本软件”）。本软件是开源、免费、非商业的个人学习交流工具。请在使用前完整阅读并理解以下条款；点击“同意并继续”即表示您已阅读并同意本协议，如不同意，请退出并停止使用本软件。</p>
    ${AGREEMENT_SECTIONS.map(section => `
      <div class="agreement-section-title">${section.title}</div>
      <ul class="agreement-list">
        ${section.items.map(item => `<li>${item}</li>`).join('')}
      </ul>
    `).join('')}
    <p class="agreement-meta">协议版本 ${AGREEMENT_META.version} · 更新日期 ${AGREEMENT_META.updated} · XMusic 项目组</p>
  `;
}

const ALBUM_DETAILS = {
  al_fantasy_live: {
    id: 'al_fantasy_live',
    name: '依然范特西',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    platform: '网易云音乐',
    coverGrad: 0,
    releaseDate: '2006-09-05',
    company: '杰威尔音乐',
    bio: '周杰伦第七张个人录音室专辑，延续《范特西》天马行空的音乐想象，收录《千里之外》《听妈妈的话》《菊花台》等代表作。',
    trackIds: ['t1', 'st23', 'st7', 'st9', 'st10'],
    fallbackMode: false
  },
  al_capricorn: {
    id: 'al_capricorn',
    name: '魔杰座',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    platform: 'QQ音乐',
    coverGrad: 2,
    releaseDate: '2008-10-15',
    company: '杰威尔音乐',
    bio: '以魔术师与小丑为灵感，融合民谣、中国风与摇滚元素，包含《稻香》《兰亭序》《说好的幸福呢》《花海》。',
    trackIds: ['t2', 'st8', 'st17', 'st18'],
    fallbackMode: false
  },
  al_chopin: {
    id: 'al_chopin',
    name: '十一月的萧邦',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    platform: '网易云音乐',
    coverGrad: 3,
    releaseDate: '2005-11-01',
    company: '阿尔发音乐',
    bio: '向古典钢琴诗人致敬的经典专辑，古典弦乐与 R&B 旋律交织，收录《夜曲》《发如雪》《枫》《珊瑚海》。',
    trackIds: ['st10', 'st13', 'st14', 'st21'],
    fallbackMode: false
  },
  al_busy: {
    id: 'al_busy',
    name: '我很忙',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    platform: '酷我音乐',
    coverGrad: 5,
    releaseDate: '2007-11-02',
    company: '杰威尔音乐',
    bio: '开启乡村牛仔与轻松民谣曲风的新篇章，涵盖《青花瓷》《彩虹》《蒲公英的约定》《最长的电影》。',
    trackIds: ['st9', 'st19', 'st20', 'st22'],
    fallbackMode: false
  },
  al_qilixiang: {
    id: 'al_qilixiang',
    name: '七里香',
    artist: '周杰伦',
    artistIds: ['ar_jay'],
    platform: '网易云音乐',
    coverGrad: 1,
    releaseDate: '2004-08-03',
    company: '阿尔发音乐',
    bio: '夏日风物诗般的经典唱片，《七里香》《搁浅》勾勒出纯粹温柔的青春画面。',
    trackIds: ['st7', 'st11'],
    fallbackMode: false
  },
  al_changyou: {
    id: 'al_changyou',
    name: '唱游',
    artist: '王菲',
    artistIds: ['ar_faye'],
    platform: '酷我音乐',
    coverGrad: 4,
    releaseDate: '1998-10-02',
    company: 'EMI 百代唱片',
    bio: '华语乐坛极具先锋色彩的专辑，收录传唱至今的抒情经典《红豆》。',
    trackIds: ['t3'],
    fallbackMode: false
  },
  al_wgo: {
    id: 'al_wgo',
    name: 'What\'s Going On...?',
    artist: '陈奕迅',
    artistIds: ['ar_eason'],
    platform: '酷狗音乐',
    coverGrad: 5,
    releaseDate: '2006-11-23',
    company: '新艺宝唱片',
    bio: '陈奕迅粤语代表作专辑之一，探讨都市情感与人际温度，《富士山下》成为时代金曲。',
    trackIds: ['t4', 'st24'],
    fallbackMode: false
  }
};

const ARTIST_DETAILS = {
  ar_jay: {
    id: 'ar_jay',
    name: '周杰伦',
    alias: 'Jay Chou',
    platform: '网易云音乐',
    avatarGrad: 0,
    songCount: 186,
    albumCount: 15,
    bio: '华语流行乐男歌手、音乐人、演员、导演。将 R&B、嘻哈与中国风融入华语流行音乐，代表作《晴天》《七里香》《青花瓷》《夜曲》。',
    hotTrackIds: ['t1', 't2', 'st7', 'st8', 'st9', 'st10', 'st11', 'st12', 'st13', 'st14', 'st15', 'st16', 'st17', 'st18', 'st19', 'st20', 'st21', 'st22', 'st23'],
    albumIds: ['al_fantasy_live', 'al_capricorn', 'al_chopin', 'al_busy', 'al_qilixiang'],
    fallbackMode: false
  },
  ar_eason: {
    id: 'ar_eason',
    name: '陈奕迅',
    alias: 'Eason Chan',
    platform: '酷狗音乐',
    avatarGrad: 5,
    songCount: 312,
    albumCount: 28,
    bio: '华语流行乐男歌手、演员。以细腻饱满的嗓音与极富感染力的叙事唱腔著称，代表作《富士山下》《十年》《浮夸》《因为爱情》。',
    hotTrackIds: ['t4', 'st24'],
    albumIds: ['al_wgo'],
    fallbackMode: false
  },
  ar_faye: {
    id: 'ar_faye',
    name: '王菲',
    alias: 'Faye Wong',
    platform: '酷我音乐',
    avatarGrad: 4,
    songCount: 224,
    albumCount: 20,
    bio: '华语流行乐女歌手、词曲作者，声线空灵澄澈，横跨另类流行与抒情经典，代表作《红豆》《匆匆那年》《因为爱情》。',
    hotTrackIds: ['t3', 'st24'],
    albumIds: ['al_changyou'],
    fallbackMode: false
  },
  ar_lara: {
    id: 'ar_lara',
    name: '梁心颐',
    alias: 'Lara Veronin',
    platform: '网易云音乐',
    avatarGrad: 3,
    songCount: 48,
    albumCount: 6,
    bio: '华语流行乐女歌手，前南拳妈妈主唱成员，清亮甜美的声线极具辨识度，曾与周杰伦合唱《珊瑚海》《蛇舞》。',
    hotTrackIds: ['st14'],
    albumIds: ['al_chopin'],
    fallbackMode: false
  },
  ar_fei: {
    id: 'ar_fei',
    name: '费玉清',
    alias: 'Yu-Ching Fei',
    platform: 'QQ音乐',
    avatarGrad: 1,
    songCount: 280,
    albumCount: 32,
    bio: '华语乐坛经典男高音歌手，唱腔温润清亮，与周杰伦跨界合作的《千里之外》成为中西合璧经典。',
    hotTrackIds: ['st23'],
    albumIds: ['al_fantasy_live'],
    fallbackMode: false
  }
};

function getArtistDetailData(nameOrId, preferredPlatform = '聚合搜索') {
  const key = String(nameOrId || '').trim();
  const matched = ARTIST_DETAILS[key]
    || Object.values(ARTIST_DETAILS).find(a => a.name === key || a.alias === key);
  if (matched) return matched;
  const matchedTracks = SEARCH_DEMO_TRACKS.filter(t =>
    t.artist.split(/[/、,&]/).map(s => s.trim()).includes(key)
  );
  const albumNames = [...new Set(matchedTracks.map(t => t.album).filter(Boolean))];
  return {
    id: `fallback_artist_${key}`,
    name: key || '未知歌手',
    alias: '',
    platform: preferredPlatform || '聚合搜索',
    avatarGrad: key.length % COVER_GRADIENTS.length,
    songCount: matchedTracks.length,
    albumCount: albumNames.length,
    bio: '',
    hotTrackIds: matchedTracks.map(t => t.id),
    albumIds: [],
    fallbackAlbums: albumNames.map((alb, idx) => ({
      id: `fallback_album_${alb}`,
      name: alb,
      artist: key || '未知歌手',
      platform: preferredPlatform || '聚合搜索',
      coverGrad: (idx + 2) % COVER_GRADIENTS.length,
      releaseDate: matchedTracks.find(t => t.album === alb)?.releaseDate || '',
      trackCount: matchedTracks.filter(t => t.album === alb).length,
      fallbackMode: true
    })),
    fallbackMode: true
  };
}

function getAlbumDetailData(nameOrId, fallbackArtist = '', preferredPlatform = '聚合搜索') {
  const key = String(nameOrId || '').trim();
  const matched = ALBUM_DETAILS[key]
    || Object.values(ALBUM_DETAILS).find(a => a.name === key);
  if (matched) return matched;
  const matchedTracks = SEARCH_DEMO_TRACKS.filter(t => t.album === key);
  const first = matchedTracks[0];
  return {
    id: `fallback_album_${key}`,
    name: key || '未知专辑',
    artist: first?.artist || fallbackArtist || '未知歌手',
    artistIds: first?.artistIds || [],
    platform: first?.platform || preferredPlatform || '聚合搜索',
    coverGrad: first ? first.grad : key.length % COVER_GRADIENTS.length,
    releaseDate: first?.releaseDate || '',
    company: '',
    bio: '',
    trackIds: matchedTracks.map(t => t.id),
    fallbackMode: true
  };
}

registerGlobals({
  THEME_PRESETS,
  DYNAMIC_SIM,
  COVER_GRADIENTS,
  playlistArt,
  PLAYLISTS,
  TRACKS,
  SEARCH_DEMO_TRACKS,
  LOCAL_TRACKS,
  SEARCH_DEMO_PLAYLISTS,
  ARTIST_DETAILS,
  ALBUM_DETAILS,
  getArtistDetailData,
  getAlbumDetailData,
  DISCOVER_PLATFORMS,
  PLATFORM_DISCOVER_CONFIG,
  SOURCES,
  CACHE_LIMITS,
  WEBDAV_RESTORE_MODES,
  AGREEMENT_META,
  findTrackById,
  getPlatformDisplayName,
  getPlatformCompactChar,
  agreementDocumentHtml,
});

export {
  THEME_PRESETS,
  DYNAMIC_SIM,
  COVER_GRADIENTS,
  playlistArt,
  PLAYLISTS,
  TRACKS,
  SEARCH_DEMO_TRACKS,
  LOCAL_TRACKS,
  SEARCH_DEMO_PLAYLISTS,
  ARTIST_DETAILS,
  ALBUM_DETAILS,
  getArtistDetailData,
  getAlbumDetailData,
  DISCOVER_PLATFORMS,
  PLATFORM_DISCOVER_CONFIG,
  SOURCES,
  CACHE_LIMITS,
  WEBDAV_RESTORE_MODES,
  AGREEMENT_META,
  findTrackById,
  getPlatformDisplayName,
  getPlatformCompactChar,
  agreementDocumentHtml,
};
