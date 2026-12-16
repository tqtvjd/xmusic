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

          const bufferUtils = {
            from(input, encoding) {
              if (input instanceof Uint8Array) return new Uint8Array(input);
              if (Array.isArray(input)) return new Uint8Array(input);
              const text = String(input == null ? '' : input);
              const enc = String(encoding || 'utf8').toLowerCase();
              if (enc === 'base64') return fromBase64(text);
              if (enc === 'hex') return fromHex(text);
              return encodeUtf8(text);
            },
            bufToString(buf, format) {
              const bytes = buf instanceof Uint8Array ? buf : new Uint8Array(buf || []);
              const fmt = String(format || 'utf8').toLowerCase();
              if (fmt === 'base64') return toBase64(bytes);
              if (fmt === 'hex') return toHex(bytes);
              return decodeUtf8(bytes);
            }
          };

          const cryptoUtils = {
            md5(str) {
              return host.md5(hostToken, String(str == null ? '' : str));
            },
            randomBytes(size) {
              const len = Math.min(65536, Math.max(0, Number(size) || 0));
              const bytes = new Uint8Array(len);
              for (let i = 0; i < len; i++) {
                bytes[i] = Math.floor(Math.random() * 256);
              }
              return bytes;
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

          if (typeof globalThis.setTimeout === 'undefined') {
            globalThis.setTimeout = function(fn, ms, ...args) {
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

          let nextHttpId = 1;
          const pendingHttpCallbacks = Object.create(null);

          lockGlobal('__lxForgetCallbacks', function(httpIds, timerIds) {
            httpIds.forEach(id => { delete pendingHttpCallbacks[id]; });
            timerIds.forEach(id => { delete timerCallbacks[id]; });
          });

          function request(url, optionsOrCallback, maybeCallback) {
            let options = {};
            let callback = maybeCallback;
            if (typeof optionsOrCallback === 'function') {
              callback = optionsOrCallback;
            } else if (optionsOrCallback && typeof optionsOrCallback === 'object') {
              options = optionsOrCallback;
            }

            const headers = Object.assign({}, options.headers || {});
            let reqBody = null;
            if (options.body != null) {
              reqBody = typeof options.body === 'string' ? options.body : JSON.stringify(options.body);
            } else if (options.form != null) {
              reqBody = typeof options.form === 'string' ? options.form : encodeFormObject(options.form);
              const hasContentType = Object.keys(headers).some(k => k.toLowerCase() === 'content-type');
              if (!hasContentType) {
                headers['Content-Type'] = 'application/x-www-form-urlencoded';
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
              timeout: typeof options.timeout === 'number' ? options.timeout : null
            });

            host.startHttpRequest(hostToken, reqId, payload);

            return function cancel() {
              delete pendingHttpCallbacks[reqId];
              host.cancelHttpRequest(hostToken, reqId);
            };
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
              const parsedBody = tryParseJsonBody(res.body);
              const resp = {
                statusCode: res.statusCode,
                headers: res.headers || {},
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
            crypto: Object.freeze(cryptoUtils)
          });

          globalThis.lx = Object.freeze({
            version: '2.0.0',
            env: 'mobile',
            currentScriptInfo: JSON.parse($escapedMetaJson),
            EVENT_NAMES: Object.freeze(EVENT_NAMES),
            on: function(eventName, handler) {
              if (typeof handler !== 'function') return;
              if (!listeners[eventName]) listeners[eventName] = [];
              listeners[eventName].push(handler);
            },
            send: function(eventName, data) {
              host.onSend(hostToken, String(eventName), JSON.stringify(data || {}));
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
