const assert = require('node:assert/strict');
const { spawn } = require('node:child_process');
const fs = require('node:fs/promises');
const os = require('node:os');
const path = require('node:path');
const { setTimeout: sleep } = require('node:timers/promises');
const { pathToFileURL } = require('node:url');

const prototype = pathToFileURL(path.join(__dirname, '../docs/ui-prototype/standalone/playback-accessibility.html'));
const edge = process.argv[2] || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';

async function waitFor(read) {
  for (let attempt = 0; attempt < 50; attempt++) {
    const result = await read();
    if (result) return result;
    await sleep(100);
  }
  throw new Error('等待浏览器或原型加载超时');
}

async function checkPrototype(call) {
  async function evaluate(expression) {
    const response = await call('Runtime.evaluate', { expression, returnByValue: true });
    assert.ok(!response.exceptionDetails, expression);
    return response.result.value;
  }

  async function press(key, windowsVirtualKeyCode, text) {
    const event = { key, code: key === ' ' ? 'Space' : key, windowsVirtualKeyCode };
    await call('Input.dispatchKeyEvent', { ...event, type: 'keyDown' });
    if (text) await call('Input.dispatchKeyEvent', { ...event, type: 'char', text });
    await call('Input.dispatchKeyEvent', { ...event, type: 'keyUp' });
  }

  async function node(id) {
    const { nodes } = await call('Accessibility.getFullAXTree');
    return nodes.find(item => item.name?.value === id);
  }

  await call('Emulation.setDeviceMetricsOverride', { width: 320, height: 650, deviceScaleFactor: 1, mobile: false });
  const navigation = await call('Page.navigate', { url: prototype.href });
  assert.ok(!navigation.errorText, navigation.errorText);
  await waitFor(() => evaluate("Boolean(document.querySelector('#seek'))"));
  await call('Accessibility.enable');

  const slider = await node('播放进度');
  assert.equal(slider?.role?.value, 'slider');
  assert.match(slider.description.value, /1 分 23 秒，共 4 分 5 秒/);
  assert.match((await node('播放模式')).description.value, /顺序播放/);

  await press('Tab', 9);
  assert.equal(await evaluate('document.activeElement.id'), 'unknown-duration');
  await press('Tab', 9);
  assert.equal(await evaluate('document.activeElement.id'), 'seek');
  assert.equal(await evaluate("document.activeElement.matches(':focus-visible')"), true);
  await press('ArrowRight', 39);
  assert.equal(await evaluate("document.querySelector('#elapsed').textContent"), '01:24');
  await press('Home', 36);
  await press('ArrowLeft', 37);
  assert.equal(await evaluate("document.querySelector('#seek').value"), '0');
  await press('End', 35);
  await press('ArrowRight', 39);
  assert.equal(await evaluate("document.querySelector('#seek').value"), '245');

  // 时间显示切换：Tab 顺序为 seek → duration-toggle → mode，Enter/Space 切换且语义名称随值更新。
  await press('Tab', 9);
  assert.equal(await evaluate('document.activeElement.id'), 'duration-toggle');
  assert.equal((await node('总时长 4 分 5 秒，点击切换为剩余时长'))?.role?.value, 'button');
  await press('Enter', 13, '\r');
  assert.equal(await evaluate("document.querySelector('#duration').textContent"), '-00:00');
  assert.equal((await node('剩余时长 0 秒，点击切换为总时长'))?.role?.value, 'button');
  await evaluate("document.querySelector('#duration-toggle').focus()");
  await press(' ', 32, ' ');
  assert.equal(await evaluate("document.querySelector('#duration').textContent"), '04:05');

  await evaluate("document.querySelector('#unknown-duration').focus()");
  await press(' ', 32, ' ');
  assert.equal(await evaluate("document.querySelector('#seek').disabled"), true);
  assert.equal(await evaluate("document.querySelector('#duration').textContent"), '--:--');
  assert.equal(await evaluate("document.querySelector('#duration-toggle').disabled"), true);
  assert.equal((await node('播放进度')).properties.find(property => property.name === 'disabled')?.value.value, true);
  await press('Tab', 9);
  assert.equal(await evaluate('document.activeElement.id'), 'mode');
  for (const label of ['列表循环', '单曲循环', '随机播放', '顺序播放']) {
    await press('Enter', 13, '\r');
    assert.equal((await node('播放模式')).description.value, `当前：${label}`);
  }

  await evaluate("document.querySelector('#unknown-duration').focus()");
  await press(' ', 32, ' ');
  assert.equal(await evaluate("document.querySelector('#seek').disabled"), false);
  assert.equal(await evaluate("document.querySelector('#elapsed').textContent"), '04:05');
  await evaluate("document.documentElement.style.fontSize = '200%'");
  assert.equal(await evaluate('innerWidth === 320 && document.documentElement.scrollWidth <= innerWidth'), true);
  console.log('播放控件原型通过：320 px 与 200% 根字号、键盘焦点、进度边界、语义树、未知时长和播放模式。');
}

async function run() {
  const profile = await fs.mkdtemp(path.join(os.tmpdir(), 'xmusic-a11y-'));
  const browser = spawn(edge, ['--headless=new', '--disable-extensions', '--remote-debugging-port=0',
    `--user-data-dir=${profile}`, 'about:blank'], { stdio: 'ignore', windowsHide: true });
  let launchError;
  browser.once('error', error => { launchError = error; });
  let socket;
  try {
    const portFile = path.join(profile, 'DevToolsActivePort');
    const port = await waitFor(async () => {
      if (launchError) throw launchError;
      return (await fs.readFile(portFile, 'utf8').catch(() => '')).split('\n')[0].trim();
    });
    const reply = await fetch(`http://127.0.0.1:${port}/json/list`, { signal: AbortSignal.timeout(5000) });
    const tab = (await reply.json()).find(item => item.type === 'page');
    assert.ok(tab?.webSocketDebuggerUrl, '找不到浏览器调试页面');
    socket = new WebSocket(tab.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => {
      socket.onopen = resolve;
      socket.onerror = reject;
    });
    let commandId = 0;
    await checkPrototype(async (method, params = {}) => {
      const id = ++commandId;
      return new Promise((resolve, reject) => {
        const timeout = setTimeout(() => reject(new Error(`${method} 超时`)), 5000);
        socket.onmessage = ({ data }) => {
          const response = JSON.parse(data);
          if (response.id !== id) return;
          clearTimeout(timeout);
          if (response.error) reject(new Error(`${method}：${response.error.message}`));
          else resolve(response.result);
        };
        socket.send(JSON.stringify({ id, method, params }));
      });
    });
  } finally {
    if (socket?.readyState === WebSocket.OPEN) {
      const closed = new Promise(resolve => socket.addEventListener('close', resolve, { once: true }));
      socket.send(JSON.stringify({ id: 0, method: 'Browser.close' }));
      await Promise.race([closed, sleep(3000, undefined, { ref: false })]);
      socket.close();
    }
    if (browser.exitCode === null) browser.kill();
    await fs.rm(profile, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 });
  }
}

run().catch(error => {
  console.error(error);
  process.exitCode = 1;
});
