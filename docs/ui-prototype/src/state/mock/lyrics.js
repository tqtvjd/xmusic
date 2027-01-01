import { registerGlobals } from '../../core/registry.js';

const LYRICS = [
  '故事的小黄花 从出生那年就飘着',
  '童年的荡秋千 随记忆一直晃到现在',
  'Re So So Si Do Si La So La Si Si Si Si La Si La So',
  '吹着前奏望着天空 我想起花瓣试着掉落',
  '为你翘课的那一天 花落的那一天',
  '教室的那一间 我怎么看不见',
  '消失的下雨天 我好想再淋一遍',
  '没想到失去的勇气我还留着',
  '好想再问一遍 你会等待还是离开',
  '刮风这天 我试过握着你手',
  '但偏偏 雨渐渐 大到我看你不见',
  '还要多久 我才能在你身边',
  '等到放晴的那天 也许我会比较好一点'
];

const LYRIC_TRANSLATIONS = [
  'The little yellow flower of the story has been drifting since the year I was born',
  'The swing of childhood sways along with memories until now',
  'Re So So Si Do Si La So La Si Si Si Si La Si La So',
  'Humming the intro and gazing at the sky, I recall petals trying to fall',
  'The day I skipped class for you, the day the blossoms fell',
  'That classroom we once knew, why can I no longer see it',
  'The rainy day that vanished, how I wish to walk in it once more',
  'Never expected I still keep the courage I thought I lost',
  'Want to ask you one more time: will you wait or leave',
  'On this windy day, I tried to hold your hand',
  'Yet the rain grew heavier until you faded from my sight',
  'How much longer until I can be by your side',
  'When the sunny day finally arrives, maybe I will feel a little better'
];

/* P2-03 歌词偏移：与 LYRICS 一一对应的模拟 LRC 时间戳（毫秒，每句约 3.5–4.5s 便于原型观察滚动） */
const LYRIC_TIMES = [0, 3500, 7500, 11500, 15500, 19500, 23500, 27500, 31500, 35500, 39500, 44000, 48500];
const TRACK_DURATION_MS = 269000;

/* 偏移按「平台 + 曲目标识」持久化；正值表示歌词整体延后（歌词比声音慢） */

registerGlobals({
  LYRICS,
  LYRIC_TRANSLATIONS,
  LYRIC_TIMES,
  TRACK_DURATION_MS,
});

export {
  LYRICS,
  LYRIC_TRANSLATIONS,
  LYRIC_TIMES,
  TRACK_DURATION_MS,
};
