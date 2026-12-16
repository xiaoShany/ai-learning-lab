/* ============================================================
   接口层：唯一出口
   - mock 模式：走 MockApi（字段与后端一致）
   - real 模式：直连 ai-springai（:8080），统一处理 ApiResult 包裹
   注意：后端所有异常都被 GlobalExceptionHandler 收敛成
   HTTP 200 + {success:false}，因此不能只看 HTTP 状态码。
   ============================================================ */

window.API = (function () {

  const cfg = {
    mode: 'mock',
    base: 'http://localhost:8080'
  };

  function setConfig(next) {
    if (next.mode) cfg.mode = next.mode;
    if (next.base) cfg.base = next.base.replace(/\/+$/, '');
  }

  function getConfig() {
    return Object.assign({}, cfg);
  }

  function isMock() {
    return cfg.mode === 'mock';
  }

  function buildUrl(path, query) {
    const url = new URL(cfg.base + path);
    if (query) {
      Object.keys(query).forEach(key => {
        const value = query[key];
        if (value === undefined || value === null || value === '') return;
        url.searchParams.set(key, value);
      });
    }
    return url.toString();
  }

  function apiError(message, extra) {
    const err = new Error(message);
    err.name = 'ApiError';
    Object.assign(err, extra || {});
    return err;
  }

  async function httpJson(path, options) {
    const opts = options || {};
    const url = buildUrl(path, opts.query);
    const headers = Object.assign({ Accept: 'application/json' }, opts.headers || {});
    let body;
    if (opts.body !== undefined) {
      headers['Content-Type'] = 'application/json';
      body = JSON.stringify(opts.body);
    }

    let res;
    try {
      res = await fetch(url, {
        method: opts.method || 'GET',
        headers,
        body,
        signal: opts.signal
      });
    } catch (e) {
      if (e.name === 'AbortError') throw e;
      throw apiError(
        '无法连接后端（可能是跨域被浏览器拦截或服务未启动）。' +
        '后端当前未配置 CORS，见需求说明「待补接口 P0」；可先切回「演示数据」。',
        { url, network: true }
      );
    }

    const text = await res.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch (e) { /* 非 JSON 响应 */ }

    if (!json) {
      throw apiError(`接口返回格式异常（HTTP ${res.status}），期望 JSON。`, { url, status: res.status });
    }
    return { url, status: res.status, json };
  }

  /** 解包 ApiResult；后端非包裹型接口（/api/reflect/run）原样返回 */
  function unwrap(res) {
    const json = res.json;
    if (json && typeof json.success === 'boolean') {
      if (!json.success) {
        throw apiError(json.message || '服务处理失败', { url: res.url, status: res.status, payload: json });
      }
      return json.data;
    }
    return json;
  }

  async function readEnvelope(res) {
    const json = res.json;
    if (json && typeof json.success === 'boolean') {
      return { ok: json.success, data: json.data, message: json.message, url: res.url };
    }
    return { ok: true, data: json, message: 'ok', url: res.url };
  }

  /* ---------------- 对话 ---------------- */

  /** 基础对话：SSE 流式，逐段回调 */
  async function streamAnswer({ message, conversationId, onChunk, signal }) {
    if (isMock()) return window.MockApi.streamAnswer({ message, conversationId, onChunk, signal });

    const started = performance.now();
    const url = buildUrl('/api/chat/stream', { message, conversationId });
    let res;
    try {
      res = await fetch(url, { headers: { Accept: 'text/event-stream' }, signal });
    } catch (e) {
      if (e.name === 'AbortError') throw e;
      throw apiError('无法连接流式接口，请确认后端已启动且允许跨域（待补 P0）。', { url, network: true });
    }
    if (!res.ok || !res.body) {
      throw apiError(`流式接口返回 HTTP ${res.status}`, { url, status: res.status });
    }

    const reader = res.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buffer = '';
    let full = '';

    while (true) {
      const chunk = await reader.read();
      if (chunk.done) break;
      buffer += decoder.decode(chunk.value, { stream: true }).replace(/\r/g, '');
      let index;
      while ((index = buffer.indexOf('\n\n')) >= 0) {
        const frame = buffer.slice(0, index);
        buffer = buffer.slice(index + 2);
        const data = frame.split('\n')
          .filter(line => line.startsWith('data:'))
          .map(line => line.slice(5).replace(/^ /, ''))
          .join('\n');
        if (data) {
          full += data;
          onChunk(data);
        }
      }
    }
    return { text: full, ms: Math.round(performance.now() - started) };
  }

  /** 业务网关：带护栏、脱敏、审计 */
  async function gatewayAsk({ message, conversationId, tenantId, userId }) {
    if (isMock()) return window.MockApi.gatewayAsk({ message, conversationId, tenantId, userId });

    const res = await httpJson('/api/business/agent/ask', {
      method: 'POST',
      headers: { 'X-Tenant-Id': tenantId, 'X-User-Id': userId },
      body: { message, conversationId, extra: null }
    });
    const env = await readEnvelope(res);
    return env;
  }

  async function agentNative({ q }) {
    if (isMock()) return window.MockApi.agentNative({ q });
    return unwrap(await httpJson('/api/agent/native', { query: { q } }));
  }

  async function agentReact({ q }) {
    if (isMock()) return window.MockApi.agentReact({ q });
    return unwrap(await httpJson('/api/agent/react', { query: { q } }));
  }

  async function multiAgent({ q }) {
    if (isMock()) return window.MockApi.multiAgent({ q });
    return unwrap(await httpJson('/api/multiagent/handle', { query: { q } }));
  }

  async function ragAsk({ q, tenantId }) {
    if (isMock()) return window.MockApi.ragAsk({ q, tenantId });
    return unwrap(await httpJson('/api/rag/ask', { query: { q, tenantId } }));
  }

  async function reflect({ q }) {
    if (isMock()) return window.MockApi.reflect({ q });
    return unwrap(await httpJson('/api/reflect/run', { query: { q } }));
  }

  /* ---------------- 工单 ---------------- */

  async function listTickets() {
    if (isMock()) return window.MockApi.listTickets();
    return null; // 后端无列表接口，由页面用本地缓存兜底
  }

  async function startTicket({ question }) {
    if (isMock()) return window.MockApi.startTicket({ question });
    return unwrap(await httpJson('/api/workflow/ticket/start', {
      method: 'POST',
      body: { question }
    }));
  }

  async function getTicket({ ticketId }) {
    if (isMock()) return window.MockApi.getTicket(ticketId);
    return unwrap(await httpJson(`/api/workflow/ticket/${encodeURIComponent(ticketId)}`));
  }

  async function reviewTicket({ ticketId, approved, reviewer, comment }) {
    if (isMock()) return window.MockApi.reviewTicket({ ticketId, approved, reviewer, comment });
    return unwrap(await httpJson(`/api/workflow/ticket/${encodeURIComponent(ticketId)}/review`, {
      method: 'POST',
      query: { approved: String(approved), reviewer, comment }
    }));
  }

  /* ---------------- 审计 / 知识库 ---------------- */

  async function audit({ limit }) {
    if (isMock()) return window.MockApi.audit({ limit });
    return unwrap(await httpJson('/api/business/audit', { query: { limit } }));
  }

  async function ragSearch({ q, tenantId, topK, threshold }) {
    if (isMock()) return window.MockApi.ragSearch({ q, tenantId, topK, threshold });
    return unwrap(await httpJson('/api/rag/search', { query: { q, tenantId, topK, threshold } }));
  }

  async function ragIngest({ title, tenantId, text }) {
    if (isMock()) return window.MockApi.ragIngest({ title, tenantId, text });
    return unwrap(await httpJson('/api/rag/ingest', {
      method: 'POST',
      body: { title, tenantId, text }
    }));
  }

  async function health() {
    if (isMock()) return window.MockApi.health();
    try {
      const res = await fetch(cfg.base + '/actuator/health', { headers: { Accept: 'application/json' } });
      const json = await res.json();
      return { status: json.status || 'UNKNOWN' };
    } catch (e) {
      return { status: 'DOWN', error: e.message };
    }
  }

  return {
    setConfig, getConfig, isMock,
    streamAnswer, gatewayAsk, agentNative, agentReact, multiAgent, ragAsk, reflect,
    listTickets, startTicket, getTicket, reviewTicket,
    audit, ragSearch, ragIngest, health
  };
})();
