package com.xmusic.core.script

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 生成注入到 QuickJS 全局环境的 globalThis.lx v2 引导脚本。
 */
internal object LxBootstrapScript {

    fun build(metaJson: String, hostToken: String): String {
        val escapedMetaJson = Json.encodeToString(metaJson)
        val escapedToken = Json.encodeToString(hostToken)
        return """
        (function() {
          const host = globalThis.__lxHost;
          const hostToken = $escapedToken;
          try { delete globalThis.__lxHost; } catch (_) {}
          if (typeof globalThis.__lxHost !== 'undefined') {
            try { globalThis.__lxHost = undefined; } catch (_) {}
          }
          function lockGlobal(name, value) {
            Object.defineProperty(globalThis, name, {
              value: value,
              writable: false,
              configurable: false,
              enumerable: false
            });
          }
          const listeners = {};
          const EVENT_NAMES = {
            inited: 'inited',
            request: 'request',
            updateAlert: 'updateAlert'
          };

          const base64Chars = 'ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/';

          function encodeUtf8(str) {
            const bytes = [];
            for (let i = 0; i < str.length; i++) {
              let code = str.charCodeAt(i);
              if (code < 0x80) {
                bytes.push(code);
              } else if (code < 0x800) {
                bytes.push(0xc0 | (code >> 6), 0x80 | (code & 0x3f));
              } else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
                const next = str.charCodeAt(++i);
                const cp = 0x10000 + (((code - 0xd800) << 10) | (next - 0xdc00));
                bytes.push(
                  0xf0 | (cp >> 18),
                  0x80 | ((cp >> 12) & 0x3f),
                  0x80 | ((cp >> 6) & 0x3f),
                  0x80 | (cp & 0x3f)
                );
              } else {
                bytes.push(0xe0 | (code >> 12), 0x80 | ((code >> 6) & 0x3f), 0x80 | (code & 0x3f));
              }
            }
            return new Uint8Array(bytes);
          }

          function decodeUtf8(bytes) {
            let out = '';
            let i = 0;
            while (i < bytes.length) {
              const b1 = bytes[i++];
              if (b1 < 0x80) {
                out += String.fromCharCode(b1);
              } else if ((b1 & 0xe0) === 0xc0) {
                const b2 = bytes[i++] & 0x3f;
                out += String.fromCharCode(((b1 & 0x1f) << 6) | b2);
              } else if ((b1 & 0xf0) === 0xe0) {
                const b2 = bytes[i++] & 0x3f;
                const b3 = bytes[i++] & 0x3f;
                out += String.fromCharCode(((b1 & 0x0f) << 12) | (b2 << 6) | b3);
              } else {
                const b2 = bytes[i++] & 0x3f;
                const b3 = bytes[i++] & 0x3f;
                const b4 = bytes[i++] & 0x3f;
                const cp = ((b1 & 0x07) << 18) | (b2 << 12) | (b3 << 6) | b4;
                const adj = cp - 0x10000;
                out += String.fromCharCode(0xd800 + (adj >> 10), 0xdc00 + (adj & 0x3ff));
              }
            }
            return out;
          }

          function toBase64(bytes) {
            let result = '';
            for (let i = 0; i < bytes.length; i += 3) {
              const b1 = bytes[i];
              const b2 = i + 1 < bytes.length ? bytes[i + 1] : 0;
              const b3 = i + 2 < bytes.length ? bytes[i + 2] : 0;
              const triplet = (b1 << 16) | (b2 << 8) | b3;
              result += base64Chars[(triplet >> 18) & 0x3f];
              result += base64Chars[(triplet >> 12) & 0x3f];
              result += i + 1 < bytes.length ? base64Chars[(triplet >> 6) & 0x3f] : '=';
              result += i + 2 < bytes.length ? base64Chars[triplet & 0x3f] : '=';
            }
            return result;
          }

          function fromBase64(str) {
            const clean = str.replace(/[^A-Za-z0-9+/=]/g, '');
            const bytes = [];
            for (let i = 0; i < clean.length; i += 4) {
              const c1 = base64Chars.indexOf(clean[i]);
              const c2 = base64Chars.indexOf(clean[i + 1]);
              const c3 = clean[i + 2] === '=' ? -1 : base64Chars.indexOf(clean[i + 2]);
              const c4 = clean[i + 3] === '=' ? -1 : base64Chars.indexOf(clean[i + 3]);
              bytes.push((c1 << 2) | (c2 >> 4));
              if (c3 >= 0) bytes.push(((c2 & 0x0f) << 4) | (c3 >> 2));
              if (c4 >= 0) bytes.push(((c3 & 0x03) << 6) | c4);
            }
            return new Uint8Array(bytes);
          }

          function toHex(bytes) {
            let out = '';
            for (let i = 0; i < bytes.length; i++) {
              out += bytes[i].toString(16).padStart(2, '0');
            }
            return out;
          }

          function fromHex(str) {
            const clean = str.trim();
            const len = Math.floor(clean.length / 2);
            const out = new Uint8Array(len);
            for (let i = 0; i < len; i++) {
              out[i] = parseInt(clean.substr(i * 2, 2), 16) || 0;
            }
            return out;
          }

          function encodeLatin1(str) {
            const bytes = new Uint8Array(str.length);
            for (let i = 0; i < str.length; i++) {
              bytes[i] = str.charCodeAt(i) & 0xff;
            }
            return bytes;
          }

          function decodeLatin1(bytes) {
            let out = '';
            for (let i = 0; i < bytes.length; i++) {
              out += String.fromCharCode(bytes[i]);
            }
            return out;
          }

          function toByteArray(input, encoding) {
            if (input instanceof Uint8Array) return new Uint8Array(input);
            if (typeof ArrayBuffer !== 'undefined') {
              if (input instanceof ArrayBuffer) return new Uint8Array(input);
              if (ArrayBuffer.isView && ArrayBuffer.isView(input)) {
                return new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
              }
            }
            if (Array.isArray(input)) return new Uint8Array(input);
            const text = String(input == null ? '' : input);
            const enc = String(encoding || 'utf8').toLowerCase();
            if (enc === 'base64') return fromBase64(text);
            if (enc === 'hex') return fromHex(text);
            if (enc === 'latin1' || enc === 'binary') return encodeLatin1(text);
            return encodeUtf8(text);
          }

          const bufferUtils = {
            from(input, encoding) {
              return toByteArray(input, encoding);
            },
            bufToString(buf, format) {
              const bytes = toByteArray(buf, 'utf8');
              const fmt = String(format || 'utf8').toLowerCase();
              if (fmt === 'base64') return toBase64(bytes);
              if (fmt === 'hex') return toHex(bytes);
              if (fmt === 'latin1' || fmt === 'binary') return decodeLatin1(bytes);
              return decodeUtf8(bytes);
            }
          };

          const cryptoUtils = {
            md5(str) {
              return host.md5(hostToken, String(str == null ? '' : str));
            },
            randomBytes(size) {
              const len = Math.min(65536, Math.max(0, Number(size) || 0));
              if (len === 0) return new Uint8Array(0);
              return fromBase64(host.randomBytes(hostToken, len));
            },
            aesEncrypt(buffer, mode, key, iv) {
              const dataBytes = bufferUtils.from(buffer == null ? '' : buffer, 'utf8');
              const keyBytes = bufferUtils.from(key == null ? '' : key, 'utf8');
              const ivBytes = (iv === undefined || iv === null || iv === '')
                ? new Uint8Array(0)
                : bufferUtils.from(iv, 'utf8');
              const rawRes = host.aesEncrypt(
                hostToken,
                toBase64(dataBytes),
                String(mode == null ? '' : mode),
                toBase64(keyBytes),
                toBase64(ivBytes)
              );
              let res;
              try {
                res = JSON.parse(rawRes);
              } catch (_) {
                throw new Error('aesEncrypt 宿主响应格式异常');
              }
              if (!res || !res.ok) {
                throw new Error((res && res.error) || 'aesEncrypt 失败');
              }
              return fromBase64(res.data || '');
            },
            rsaEncrypt(buffer, key) {
              const dataB64 = toBase64(toByteArray(buffer == null ? '' : buffer, 'utf8'));
              const keyPem = (key instanceof Uint8Array || (typeof ArrayBuffer !== 'undefined' && ArrayBuffer.isView && ArrayBuffer.isView(key)))
                ? decodeUtf8(toByteArray(key, 'utf8'))
                : String(key == null ? '' : key);
              let res;
              try {
                res = JSON.parse(host.rsaEncrypt(hostToken, dataB64, keyPem));
              } catch (_) {
                throw new Error('rsaEncrypt 宿主响应格式异常');
              }
              if (!res || !res.ok) {
                throw new Error((res && res.error) || 'rsaEncrypt 失败');
              }
              return fromBase64(res.data || '');
            }
          };

          let nextZlibId = 1;
          const pendingZlibCallbacks = Object.create(null);

          lockGlobal('__lxOnZlibResult', function(opId, rawResult) {
            const cb = pendingZlibCallbacks[opId];
            delete pendingZlibCallbacks[opId];
            if (!cb) return;
            try {
              const res = JSON.parse(rawResult);
              if (!res || !res.ok) {
                cb.reject(new Error((res && res.error) || 'zlib 处理失败'));
                return;
              }
              cb.resolve(fromBase64(res.data || ''));
            } catch (err) {
              cb.reject(err instanceof Error ? err : new Error(String(err)));
            }
          });

          const zlibUtils = {
            inflate(buffer) {
              return new Promise(function(resolve, reject) {
                const opId = String(nextZlibId++);
                pendingZlibCallbacks[opId] = { resolve: resolve, reject: reject };
                const dataB64 = toBase64(toByteArray(buffer == null ? '' : buffer, 'utf8'));
                host.startZlib(hostToken, opId, 'inflate', dataB64);
              });
            },
            deflate(buffer) {
              return new Promise(function(resolve, reject) {
                const opId = String(nextZlibId++);
                pendingZlibCallbacks[opId] = { resolve: resolve, reject: reject };
                const dataB64 = toBase64(toByteArray(buffer == null ? '' : buffer, 'utf8'));
                host.startZlib(hostToken, opId, 'deflate', dataB64);
              });
            }
          };

          function tryParseJsonBody(body) {
            if (typeof body !== 'string') return body;
            const trimmed = body.trim();
            if (!trimmed.startsWith('{') && !trimmed.startsWith('[')) {
              return body;
            }
            try {
              return JSON.parse(trimmed);
            } catch (_) {
              return body;
            }
          }

          function encodeFormObject(obj) {
            if (!obj || typeof obj !== 'object') return String(obj == null ? '' : obj);
            const parts = [];
            for (const key of Object.keys(obj)) {
              const val = obj[key];
              parts.push(encodeURIComponent(key) + '=' + encodeURIComponent(val == null ? '' : String(val)));
            }
            return parts.join('&');
          }

          if (typeof globalThis.global === 'undefined') globalThis.global = globalThis;
          if (typeof globalThis.self === 'undefined') globalThis.self = globalThis;

          function formatLogArg(arg) {
            if (arg instanceof Error) {
              const header = (arg.name ? arg.name + ': ' : '') + (arg.message || '');
              return arg.stack ? (header + '\n' + arg.stack) : (header || String(arg));
            }
            if (arg !== null && typeof arg === 'object') {
              try {
                return JSON.stringify(arg);
              } catch (_) {
                return String(arg);
              }
            }
            return String(arg);
          }

          if (typeof globalThis.console === 'undefined') {
            globalThis.console = {
              log: function(...args) { host.log(hostToken, 'log', args.map(formatLogArg).join(' ')); },
              info: function(...args) { host.log(hostToken, 'info', args.map(formatLogArg).join(' ')); },
              warn: function(...args) { host.log(hostToken, 'warn', args.map(formatLogArg).join(' ')); },
              error: function(...args) { host.log(hostToken, 'error', args.map(formatLogArg).join(' ')); },
              debug: function(...args) { host.log(hostToken, 'debug', args.map(formatLogArg).join(' ')); }
            };
          }

          let nextTimerId = 1;
          const timerCallbacks = Object.create(null);
          let abortingCallbacksDepth = 0;

          if (typeof globalThis.setTimeout === 'undefined') {
            globalThis.setTimeout = function(fn, ms, ...args) {
              if (abortingCallbacksDepth > 0) return 0;
              const id = nextTimerId++;
              const delayMs = Math.max(0, Number(ms) || 0);
              timerCallbacks[id] = function() {
                if (typeof fn === 'function') {
                  fn(...args);
                }
              };
              host.startTimer(hostToken, id, delayMs);
              return id;
            };
          }

          if (typeof globalThis.clearTimeout === 'undefined') {
            globalThis.clearTimeout = function(id) {
              delete timerCallbacks[id];
              host.cancelTimer(hostToken, id);
            };
          }

          lockGlobal('__lxOnTimer', function(id) {
            const cb = timerCallbacks[id];
            if (!cb) return;
            delete timerCallbacks[id];
            cb();
          });

          if (typeof globalThis.btoa === 'undefined') {
            globalThis.btoa = function(str) {
              const s = String(str == null ? '' : str);
              const bytes = new Uint8Array(s.length);
              for (let i = 0; i < s.length; i++) {
                bytes[i] = s.charCodeAt(i) & 0xff;
              }
              return toBase64(bytes);
            };
          }

          if (typeof globalThis.atob === 'undefined') {
            globalThis.atob = function(b64) {
              const bytes = fromBase64(String(b64 == null ? '' : b64));
              let out = '';
              for (let i = 0; i < bytes.length; i++) {
                out += String.fromCharCode(bytes[i]);
              }
              return out;
            };
          }

          if (typeof globalThis.URLSearchParams === 'undefined') {
            globalThis.URLSearchParams = class URLSearchParams {
              constructor(init) {
                this._entries = [];
                if (typeof init === 'string') {
                  const clean = init.startsWith('?') ? init.slice(1) : init;
                  if (clean) {
                    for (const pair of clean.split('&')) {
                      const idx = pair.indexOf('=');
                      if (idx >= 0) {
                        this._entries.push([
                          decodeURIComponent(pair.slice(0, idx).replace(/\+/g, ' ')),
                          decodeURIComponent(pair.slice(idx + 1).replace(/\+/g, ' '))
                        ]);
                      } else if (pair) {
                        this._entries.push([decodeURIComponent(pair.replace(/\+/g, ' ')), '']);
                      }
                    }
                  }
                } else if (init && typeof init === 'object') {
                  for (const key of Object.keys(init)) {
                    this._entries.push([String(key), String(init[key])]);
                  }
                }
              }
              append(key, value) {
                this._entries.push([String(key), String(value)]);
              }
              set(key, value) {
                const k = String(key);
                this._entries = this._entries.filter(e => e[0] !== k);
                this._entries.push([k, String(value)]);
              }
              get(key) {
                const found = this._entries.find(e => e[0] === String(key));
                return found ? found[1] : null;
              }
              toString() {
                return this._entries
                  .map(([k, v]) => encodeURIComponent(k) + '=' + encodeURIComponent(v))
                  .join('&');
              }
            };
          }

          if (typeof globalThis.URL === 'undefined') {
            const normalizePathname = function(path) {
              const leadingSlash = path.startsWith('/');
              const parts = path.split('/');
              const stack = [];
              for (let i = 0; i < parts.length; i++) {
                const seg = parts[i];
                if (seg === '' || seg === '.') {
                  if (i === parts.length - 1 && (seg === '' || seg === '.')) {
                    if (stack.length > 0 && stack[stack.length - 1] !== '') stack.push('');
                  }
                  continue;
                }
                if (seg === '..') {
                  if (stack.length > 0) {
                    if (stack[stack.length - 1] === '' && stack.length > 1) stack.pop();
                    if (stack.length > 0 && stack[stack.length - 1] !== '') stack.pop();
                  }
                  if (i === parts.length - 1 && stack.length > 0) stack.push('');
                  continue;
                }
                stack.push(seg);
              }
              const joined = stack.join('/');
              return leadingSlash ? ('/' + joined).replace(/^\/+/, '/') : ('/' + joined);
            };
            const parseAbsoluteUrl = function(raw) {
              const m = /^([a-zA-Z][a-zA-Z0-9+.-]*):\/\/([^/?#]*)([^?#]*)(\?[^#]*)?(#.*)?$/.exec(raw);
              if (!m) return null;
              const protocol = m[1].toLowerCase() + ':';
              const authority = m[2];
              if (!authority) return null;
              let userinfo = '';
              let hostPort = authority;
              const atIdx = authority.lastIndexOf('@');
              if (atIdx >= 0) {
                userinfo = authority.slice(0, atIdx);
                hostPort = authority.slice(atIdx + 1);
              }
              let username = '';
              let password = '';
              if (userinfo) {
                const colonIdx = userinfo.indexOf(':');
                if (colonIdx >= 0) {
                  username = userinfo.slice(0, colonIdx);
                  password = userinfo.slice(colonIdx + 1);
                } else {
                  username = userinfo;
                }
              }
              let hostname = '';
              let port = '';
              if (hostPort.startsWith('[')) {
                const closeIdx = hostPort.indexOf(']');
                if (closeIdx < 1) return null;
                hostname = hostPort.slice(0, closeIdx + 1).toLowerCase();
                const rest = hostPort.slice(closeIdx + 1);
                if (rest.startsWith(':')) port = rest.slice(1);
                else if (rest.length > 0) return null;
              } else {
                const colonIdx = hostPort.indexOf(':');
                if (colonIdx >= 0) {
                  hostname = hostPort.slice(0, colonIdx).toLowerCase();
                  port = hostPort.slice(colonIdx + 1);
                } else {
                  hostname = hostPort.toLowerCase();
                }
              }
              if (!hostname) return null;
              if (port && (!/^\d+$/.test(port) || Number(port) > 65535)) return null;
              if ((protocol === 'http:' && port === '80') || (protocol === 'https:' && port === '443')) {
                port = '';
              }
              const pathname = normalizePathname(m[3] || '/');
              return {
                protocol: protocol,
                username: username,
                password: password,
                hostname: hostname,
                port: port,
                pathname: pathname,
                search: m[4] || '',
                hash: m[5] || ''
              };
            };
            globalThis.URL = class URL {
              constructor(input, base) {
                const raw = String(input == null ? '' : input).trim();
                let parsed = parseAbsoluteUrl(raw);
                if (!parsed && base !== undefined && base !== null) {
                  const baseObj = base instanceof globalThis.URL ? base : new globalThis.URL(String(base));
                  if (raw.startsWith('//')) {
                    parsed = parseAbsoluteUrl(baseObj.protocol + raw);
                  } else if (raw.startsWith('#')) {
                    parsed = {
                      protocol: baseObj.protocol,
                      username: baseObj.username,
                      password: baseObj.password,
                      hostname: baseObj.hostname,
                      port: baseObj.port,
                      pathname: baseObj.pathname,
                      search: baseObj.search,
                      hash: raw
                    };
                  } else if (raw.startsWith('?')) {
                    const hashIdx = raw.indexOf('#');
                    parsed = {
                      protocol: baseObj.protocol,
                      username: baseObj.username,
                      password: baseObj.password,
                      hostname: baseObj.hostname,
                      port: baseObj.port,
                      pathname: baseObj.pathname,
                      search: hashIdx >= 0 ? raw.slice(0, hashIdx) : raw,
                      hash: hashIdx >= 0 ? raw.slice(hashIdx) : ''
                    };
                  } else {
                    const m = /^([^?#]*)(\?[^#]*)?(#.*)?$/.exec(raw);
                    if (m) {
                      const relPath = m[1] || '';
                      let nextPath;
                      let nextSearch = m[2] || '';
                      if (!relPath) {
                        nextPath = baseObj.pathname;
                        if (!nextSearch) nextSearch = baseObj.search;
                      } else if (relPath.startsWith('/')) {
                        nextPath = normalizePathname(relPath);
                      } else {
                        const baseDir = baseObj.pathname.slice(0, baseObj.pathname.lastIndexOf('/') + 1);
                        nextPath = normalizePathname(baseDir + relPath);
                      }
                      parsed = {
                        protocol: baseObj.protocol,
                        username: baseObj.username,
                        password: baseObj.password,
                        hostname: baseObj.hostname,
                        port: baseObj.port,
                        pathname: nextPath,
                        search: nextSearch,
                        hash: m[3] || ''
                      };
                    }
                  }
                }
                if (!parsed) {
                  throw new TypeError('Invalid URL: ' + raw);
                }
                this.protocol = parsed.protocol;
                this.username = parsed.username;
                this.password = parsed.password;
                this.hostname = parsed.hostname;
                this.port = parsed.port;
                this.pathname = parsed.pathname;
                this.search = parsed.search;
                this.hash = parsed.hash;
              }
              get host() {
                return this.port ? (this.hostname + ':' + this.port) : this.hostname;
              }
              get origin() {
                return this.protocol + '//' + this.host;
              }
              get href() {
                let auth = '';
                if (this.username || this.password) {
                  auth = this.username + (this.password ? (':' + this.password) : '') + '@';
                }
                return this.protocol + '//' + auth + this.host + this.pathname + this.search + this.hash;
              }
              get searchParams() {
                return new globalThis.URLSearchParams(this.search);
              }
              toString() {
                return this.href;
              }
              toJSON() {
                return this.href;
              }
            };
          }

          let nextHttpId = 1;
          const pendingHttpCallbacks = Object.create(null);

          function sanitizeDispositionParam(str) {
            return String(str == null ? '' : str).replace(/[\r\n"]/g, '_');
          }

          function sanitizeHeaderValue(str) {
            return String(str == null ? '' : str).replace(/[\r\n]/g, ' ');
          }

          function concatUint8Arrays(arrays) {
            let total = 0;
            for (let i = 0; i < arrays.length; i++) total += arrays[i].length;
            const out = new Uint8Array(total);
            let offset = 0;
            for (let i = 0; i < arrays.length; i++) {
              out.set(arrays[i], offset);
              offset += arrays[i].length;
            }
            return out;
          }

          function encodeMultipartFormData(formData) {
            const boundary = '----XMusicFormBoundary' + Math.random().toString(16).slice(2) + Date.now().toString(16);
            const parts = [];
            for (const key of Object.keys(formData)) {
              const entry = formData[key];
              if (entry === undefined) continue;
              let value = entry;
              let filename = null;
              let contentType = null;
              if (entry && typeof entry === 'object' && !(entry instanceof Uint8Array) && !Array.isArray(entry) &&
                  !(typeof ArrayBuffer !== 'undefined' && ArrayBuffer.isView && ArrayBuffer.isView(entry)) &&
                  ('value' in entry)) {
                value = entry.value;
                if (entry.options && typeof entry.options === 'object') {
                  if (entry.options.filename != null) filename = String(entry.options.filename);
                  if (entry.options.contentType != null) contentType = String(entry.options.contentType);
                }
              }
              let header = '--' + boundary + '\r\n' +
                'Content-Disposition: form-data; name="' + sanitizeDispositionParam(key) + '"';
              if (filename != null) {
                header += '; filename="' + sanitizeDispositionParam(filename) + '"';
              }
              header += '\r\n';
              if (contentType != null) {
                header += 'Content-Type: ' + sanitizeHeaderValue(contentType) + '\r\n';
              }
              header += '\r\n';
              parts.push(encodeUtf8(header));
              if (value instanceof Uint8Array || (typeof ArrayBuffer !== 'undefined' && ArrayBuffer.isView && ArrayBuffer.isView(value))) {
                parts.push(toByteArray(value, 'utf8'));
              } else {
                parts.push(encodeUtf8(String(value == null ? '' : value)));
              }
              parts.push(encodeUtf8('\r\n'));
            }
            parts.push(encodeUtf8('--' + boundary + '--\r\n'));
            return {
              boundary: boundary,
              bodyBytes: concatUint8Arrays(parts)
            };
          }

          lockGlobal('__lxForgetCallbacks', function(httpIds, timerIds, zlibIds) {
            abortingCallbacksDepth++;
            try {
              if (Array.isArray(timerIds)) timerIds.forEach(id => { delete timerCallbacks[id]; });
              if (Array.isArray(httpIds)) {
                httpIds.forEach(id => {
                  const cb = pendingHttpCallbacks[id];
                  delete pendingHttpCallbacks[id];
                  if (typeof cb === 'function') {
                    try { cb(new Error('请求已取消'), null, null); } catch (_) {}
                  }
                });
              }
              if (Array.isArray(zlibIds)) {
                zlibIds.forEach(id => {
                  const cb = pendingZlibCallbacks[id];
                  delete pendingZlibCallbacks[id];
                  if (cb && typeof cb.reject === 'function') {
                    try { cb.reject(new Error('zlib 任务已取消')); } catch (_) {}
                  }
                });
              }
            } finally {
              abortingCallbacksDepth--;
            }
          });

          function request(url, optionsOrCallback, maybeCallback) {
            let options = {};
            let callback = maybeCallback;
            if (typeof optionsOrCallback === 'function') {
              callback = optionsOrCallback;
            } else if (optionsOrCallback && typeof optionsOrCallback === 'object') {
              options = optionsOrCallback;
            }

            if (abortingCallbacksDepth > 0) {
              if (typeof callback === 'function') {
                Promise.resolve().then(() => {
                  try { callback(new Error('请求已取消'), null, null); } catch (_) {}
                });
              }
              return function cancel() {};
            }

            const headers = Object.assign({}, options.headers || {});
            let reqBody = null;
            let reqBodyBase64 = null;
            if (options.body != null) {
              if (options.body instanceof Uint8Array || ArrayBuffer.isView(options.body) || options.body instanceof ArrayBuffer) {
                reqBodyBase64 = toBase64(toByteArray(options.body, 'utf8'));
              } else {
                reqBody = typeof options.body === 'string' ? options.body : JSON.stringify(options.body);
              }
            } else if (options.form != null) {
              reqBody = typeof options.form === 'string' ? options.form : encodeFormObject(options.form);
              const hasContentType = Object.keys(headers).some(k => k.toLowerCase() === 'content-type');
              if (!hasContentType) {
                headers['Content-Type'] = 'application/x-www-form-urlencoded';
              }
            } else if (options.formData != null) {
              if (typeof options.formData === 'object') {
                const mp = encodeMultipartFormData(options.formData);
                reqBodyBase64 = toBase64(mp.bodyBytes);
                const hasContentType = Object.keys(headers).some(k => k.toLowerCase() === 'content-type');
                if (!hasContentType) {
                  headers['Content-Type'] = 'multipart/form-data; boundary=' + mp.boundary;
                }
              } else {
                reqBody = String(options.formData);
              }
            }

            const reqId = String(nextHttpId++);
            if (typeof callback === 'function') {
              pendingHttpCallbacks[reqId] = callback;
            }

            const payload = JSON.stringify({
              url: String(url || ''),
              method: String(options.method || 'GET').toUpperCase(),
              headers: headers,
              body: reqBody,
              bodyBase64: reqBodyBase64,
              timeout: typeof options.timeout === 'number' ? options.timeout : null,
              binary: Boolean(options.binary)
            });

            host.startHttpRequest(hostToken, reqId, payload);

            return function cancel() {
              delete pendingHttpCallbacks[reqId];
              host.cancelHttpRequest(hostToken, reqId);
            };
          }

          function normalizeHeadersLower(rawHeaders) {
            const out = {};
            if (!rawHeaders || typeof rawHeaders !== 'object') return out;
            for (const key of Object.keys(rawHeaders)) {
              out[key.toLowerCase()] = rawHeaders[key];
            }
            return out;
          }

          lockGlobal('__lxOnHttpResult', function(reqId, rawResult) {
            const callback = pendingHttpCallbacks[reqId];
            delete pendingHttpCallbacks[reqId];
            if (typeof callback !== 'function') return;
            try {
              const res = JSON.parse(rawResult);
              if (res.error) {
                callback(new Error(res.error), null, null);
                return;
              }
              const normalizedHeaders = normalizeHeadersLower(res.headers);
              if (res.bodyBase64 != null) {
                const binaryBody = fromBase64(res.bodyBase64);
                const resp = {
                  statusCode: res.statusCode,
                  statusMessage: res.statusMessage || '',
                  headers: normalizedHeaders,
                  bytes: binaryBody.length,
                  body: binaryBody,
                  raw: binaryBody
                };
                callback(null, resp, binaryBody);
                return;
              }
              const parsedBody = tryParseJsonBody(res.body);
              const resp = {
                statusCode: res.statusCode,
                statusMessage: res.statusMessage || '',
                headers: normalizedHeaders,
                bytes: typeof res.bodyBytes === 'number' ? res.bodyBytes : (typeof res.body === 'string' ? res.body.length : 0),
                body: parsedBody,
                raw: res.body
              };
              callback(null, resp, parsedBody);
            } catch (err) {
              callback(err instanceof Error ? err : new Error(String(err)), null, null);
            }
          });

          const frozenUtils = Object.freeze({
            buffer: Object.freeze(bufferUtils),
            crypto: Object.freeze(cryptoUtils),
            zlib: Object.freeze(zlibUtils)
          });

          globalThis.lx = Object.freeze({
            version: '2.0.0',
            env: 'mobile',
            currentScriptInfo: JSON.parse($escapedMetaJson),
            EVENT_NAMES: Object.freeze(EVENT_NAMES),
            on: function(eventName, handler) {
              if (typeof handler !== 'function') return;
              listeners[eventName] = [handler];
            },
            send: function(eventName, data) {
              host.onSend(hostToken, String(eventName), JSON.stringify(data || {}));
              return Promise.resolve();
            },
            request: request,
            utils: frozenUtils
          });

          lockGlobal('__lxDispatchRequest', function(reqId, reqJson) {
            (async function() {
              try {
                const req = JSON.parse(reqJson);
                const handlers = listeners[EVENT_NAMES.request] || [];
                if (handlers.length === 0) {
                  return { ok: false, error: '脚本未注册 request 事件监听' };
                }
                const result = await handlers[0](req);
                if (result && typeof result === 'object' && 'error' in result && result.error) {
                  return { ok: false, error: String(result.error), stack: result.error.stack ? String(result.error.stack).slice(0, 8000) : null };
                }
                const data = (result && typeof result === 'object' && 'body' in result)
                  ? result.body
                  : result;
                return { ok: true, data: data == null ? '' : data };
              } catch (err) {
                return {
                  ok: false,
                  error: err && err.message ? String(err.message) : String(err),
                  stack: err && err.stack ? String(err.stack).slice(0, 8000) : null
                };
              }
            })().then(function(res) {
              host.onDispatchResult(hostToken, String(reqId), JSON.stringify(res));
            });
          });
        })();
    """.trimIndent()
    }
}
