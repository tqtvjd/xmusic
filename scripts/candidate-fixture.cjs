// 生成覆盖安装夹具，并通过 ADB reverse 提供本地合成音频。
const fs = require('node:fs');
const http = require('node:http');

const port = 38742;
const rate = 8000;
const seconds = 360;
const pcmBytes = rate * seconds * 2;
const wav = Buffer.alloc(44 + pcmBytes);

wav.write('RIFF', 0);
wav.writeUInt32LE(wav.length - 8, 4);
wav.write('WAVEfmt ', 8);
wav.writeUInt32LE(16, 16);
wav.writeUInt16LE(1, 20);
wav.writeUInt16LE(1, 22);
wav.writeUInt32LE(rate, 24);
wav.writeUInt32LE(rate * 2, 28);
wav.writeUInt16LE(2, 32);
wav.writeUInt16LE(16, 34);
wav.write('data', 36);
wav.writeUInt32LE(pcmBytes, 40);

const tracks = ['A', 'B', 'C'].map((suffix, index) => ({
    id: String(901 + index),
    songMid: String(901 + index),
    name: '播控合成音 ' + suffix,
    artist: '本地验收',
    platform: 'KW',
    durationMs: seconds * 1000,
}));
const favorites = [
    tracks[0],
    { ...tracks[0], platform: 'WY', name: '同 ID 跨平台验收' },
    ...tracks.slice(1),
];
const categories = [
    { id: 'default', name: '默认收藏', isDefault: true, tracks: favorites },
    { id: 'local-group', name: '合成分组', tracks: [tracks[0], tracks[2]] },
];
const snapshot = { queue: tracks, currentIndex: 0, positionMs: 12500 };
const rawScript = [
    'const { EVENT_NAMES, on, send } = globalThis.lx;',
    "on(EVENT_NAMES.request, () => Promise.resolve('http://127.0.0.1:38742/tone.wav'));",
    "send(EVENT_NAMES.inited, { sources: { kw: { name: '本地验收源', type: 'music', actions: ['musicUrl'], qualitys: ['128k'] } } });",
].join('\n');
const scripts = {
    activeScriptId: 'local-session-test',
    scripts: [{ id: 'local-session-test', name: '本地验收源', rawScript }],
};

fs.mkdirSync('build', { recursive: true });
fs.writeFileSync('build/candidate-fixture-prefs.xml', [
    '<?xml version="1.0" encoding="utf-8"?>',
    '<map>',
    '<int name="agreement_accepted_version" value="1" />',
    '<string name="playback_snapshot">' + JSON.stringify(snapshot) + '</string>',
    '<string name="favorite_categories">' + JSON.stringify(categories) + '</string>',
    '<string name="favorite_tracks">' + JSON.stringify(favorites) + '</string>',
    '</map>',
].join('\n'));
fs.writeFileSync('build/candidate-fixture-scripts.json', JSON.stringify(scripts));

http.createServer((request, response) => {
    const range = /^bytes=(\d+)-(\d*)$/.exec(request.headers.range ?? '');
    const start = range ? Number(range[1]) : 0;
    const end = range?.[2] ? Math.min(Number(range[2]), wav.length - 1) : wav.length - 1;
    if (request.url !== '/tone.wav') {
        response.writeHead(404).end();
        return;
    }
    if (start > end) {
        response.writeHead(416, { 'Content-Range': 'bytes */' + wav.length }).end();
        return;
    }
    const headers = {
        'Accept-Ranges': 'bytes',
        'Content-Type': 'audio/wav',
        'Content-Length': end - start + 1,
    };
    if (range) headers['Content-Range'] = 'bytes ' + start + '-' + end + '/' + wav.length;
    response.writeHead(range ? 206 : 200, headers);
    response.end(request.method === 'HEAD' ? undefined : wav.subarray(start, end + 1));
}).listen(port, '127.0.0.1', () => console.log('隔离音频服务已就绪，端口 ' + port));
