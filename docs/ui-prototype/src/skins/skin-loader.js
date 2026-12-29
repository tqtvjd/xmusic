import { readIndex, readManifest } from './skin-schema.js';

const base = new URL('skins/', document.baseURI);
export const resourceUrl = (file, version) => new URL(file + '?v=' + version, base).href;

async function readJson(url) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 5000);
  try {
    const response = await fetch(url, { cache: 'no-store', signal: controller.signal });
    if (!response.ok) throw Error('皮肤文件读取失败');
    return await response.json();
  } finally {
    clearTimeout(timeout);
  }
}

export async function loadIndex() {
  return readIndex(await readJson(new URL('skins.json', base)));
}

export async function loadSkin(entry) {
  const manifestPath = entry.manifest ?? (entry.id + '/manifest.json');
  const data = await readJson(resourceUrl(manifestPath, entry.version));
  const skin = readManifest(data, entry);
  const images = {}, sceneImages = {};
  let legacyMini = false;
  await Promise.all(Object.entries(skin.assets).map(async ([key, file]) => {
    const img = new Image();
    img.src = resourceUrl(entry.id + '/' + file, entry.version);
    const timer = setTimeout(() => img.removeAttribute('src'), 5000);
    try {
      await img.decode();
      // 旧版合成图把唱针和盘面烘在一起，不能直接裁圆。
      if (key === 'miniVinyl') legacyMini = img.naturalWidth === 110 && img.naturalHeight === 99;
      if (img.naturalWidth && img.naturalWidth <= 2048 && img.naturalHeight <= 2048 && img.naturalWidth * img.naturalHeight <= 2097152) {
        images[key] = img.src;
        if (skin.components.scenes?.layers) sceneImages[key] = img;
      }
    } catch {
      // 可选贴图失败时保留对应的原生绘制。
    } finally {
      clearTimeout(timer);
    }
  }));
  return { ...skin, images, sceneImages, legacyMini };
}
