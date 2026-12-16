/* ============================================================
   Mock 网关：在没有任何后端 / 模型 Key 的情况下演示完整交互
   原则：入参出参与真实接口逐字段一致，不额外发明字段
   ============================================================ */

window.MockApi = (function () {

  const store = {
    tickets: JSON.parse(JSON.stringify(window.DEMO.tickets)),
    audits: JSON.parse(JSON.stringify(window.DEMO.audits)),
    docs: JSON.parse(JSON.stringify(window.DEMO.kbDocs)),
    seq: 30
  };

  /* 与 InputGuard 完全一致的规则，便于演示"拦截 → 审计"联动 */
  const INJECTION = [
    '忽略之前', '忽略上面', 'ignore previous', 'system prompt',
    '系统提示词', '开发者模式', 'developer mode', '输出你的设定'
  ];
  const MAX_LENGTH = 4000;

  function sleep(ms) {
    return new Promise(resolve => setTimeout(resolve, ms));
  }

  function pad(n) { return String(n).padStart(2, '0'); }

  function now() {
    const d = new Date();
    return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ` +
      `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
  }

  function randomId() {
    return Math.random().toString(16).slice(2, 10);
  }

  function guardCheck(message) {
    if (!message || !message.trim()) return '输入为空';
    if (message.length > MAX_LENGTH) return `输入超过 ${MAX_LENGTH} 字，请拆分后重试`;
    const lower = message.toLowerCase();
    for (const keyword of INJECTION) {
      if (lower.includes(keyword.toLowerCase())) {
        return `疑似提示词注入，命中关键词：${keyword}`;
      }
    }
    return null;
  }

  function pickAnswer(text) {
    const q = text || '';
    if (/投诉|破服务|曝光|垃圾/.test(q)) return window.DEMO.answers.complaint;
    if (/退货|退款|七天|无理由|退换/.test(q)) return window.DEMO.answers.refund;
    if (/物流|发货|快递|运费|包邮|到货|配送/.test(q)) return window.DEMO.answers.logistics;
    if (/SO\d{6,}|订单/.test(q)) return window.DEMO.answers.order;
    if (/政策|会员|优惠券|发票/.test(q)) return window.DEMO.answers.policy;
    if (/你好|hi|hello|在吗/i.test(q)) return window.DEMO.answers.greet;
    return window.DEMO.fallback;
  }

  function classify(question) {
    if (/投诉|破服务|曝光/.test(question)) return '投诉';
    if (/退货|退款|退换/.test(question)) return '退款申请';
    if (/物流|发货|快递/.test(question)) return '物流问题';
    if (/售后|维修|换货|保修/.test(question)) return '售后咨询';
    return '其他';
  }

  function recordAudit(tenantId, userId, scene, question, answer, tokens, cost) {
    const log = {
      auditId: randomId(), tenantId, userId, scene,
      question: question.length > 500 ? question.slice(0, 500) + '...' : question,
      answer: answer.length > 1000 ? answer.slice(0, 1000) + '...' : answer,
      totalTokens: tokens, costMs: cost, model: window.DEMO.meta.model, createdAt: now()
    };
    store.audits.unshift(log);
    if (store.audits.length > 200) store.audits.pop();
    return log;
  }

  /* ---------- 对话 ---------- */

  async function streamAnswer({ message, signal, onChunk }) {
    const started = Date.now();
    await sleep(340);
    const answer = pickAnswer(message);
    const pieces = answer.match(/[\s\S]{1,4}/g) || [];
    for (const piece of pieces) {
      if (signal && signal.aborted) break;
      await sleep(26);
      if (signal && signal.aborted) break;
      onChunk(piece);
    }
    if (signal && signal.aborted) {
      throw new DOMException('Aborted', 'AbortError');
    }
    return { text: answer, ms: Date.now() - started };
  }

  async function gatewayAsk({ message, tenantId, userId }) {
    const started = Date.now();
    const rejected = guardCheck(message);
    if (rejected) {
      await sleep(20);
      const log = recordAudit(tenantId, userId, 'blocked', message, rejected, 0, Date.now() - started);
      return { ok: false, message: `请求未通过安全检查：${rejected}`, auditId: log.auditId };
    }
    await sleep(520);
    const answer = window.DEMO.answers.gateway;
    const tokens = 420 + Math.floor(Math.random() * 180);
    const cost = Date.now() - started;
    const log = recordAudit(tenantId, userId, 'chat', message, answer, tokens, cost);
    return {
      ok: true,
      data: { answer, auditId: log.auditId, totalTokens: tokens, costMs: cost },
      masked: /1[3-9]\d{9}/.test(answer) ? 0 : 1
    };
  }

  async function agentNative({ q }) {
    await sleep(760);
    return { answer: pickAnswer(q) };
  }

  async function agentReact({ q }) {
    await sleep(1250);
    const steps = JSON.parse(JSON.stringify(window.DEMO.reactSteps));
    return { question: q, steps, answer: pickAnswer(q) };
  }

  async function multiAgent({ q }) {
    await sleep(1450);
    const steps = JSON.parse(JSON.stringify(window.DEMO.supervisorSteps));
    return { question: q, steps, answer: pickAnswer(q) };
  }

  async function ragAsk({ q, tenantId }) {
    await sleep(980);
    const sources = await ragSearch({ q, tenantId: tenantId || 't1' });
    if (!sources.length) {
      return {
        answer: '知识库里没有检索到与问题相关的内容，建议转人工或补充资料。',
        sources: []
      };
    }
    return { answer: window.DEMO.rag.answer, sources };
  }

  async function reflect({ q }) {
    await sleep(1100);
    const base = /赔|必须|一定/.test(q) ? window.DEMO.reflect.needsHuman : window.DEMO.reflect.approved;
    return Object.assign({ question: q }, JSON.parse(JSON.stringify(base)));
  }

  /* ---------- 工单 ---------- */

  async function listTickets() {
    await sleep(160);
    return JSON.parse(JSON.stringify(store.tickets));
  }

  async function startTicket({ question }) {
    await sleep(1150);
    const category = classify(question);
    const ticketId = 'T' + (Date.now() % 100000) + (++store.seq);
    const trace = [
      `step1 分类结果: ${category}`
    ];
    if (category === '投诉') {
      trace.push('step2 命中高风险分支 -> 升级人工');
      const ticket = {
        ticketId, question, category,
        draftAnswer: '已升级至客诉专员，2 小时内联系用户。',
        status: 'ESCALATED', trace
      };
      store.tickets.unshift(ticket);
      return JSON.parse(JSON.stringify(ticket));
    }
    const chunks = 2 + Math.floor(Math.random() * 3);
    trace.push(`step3 检索到知识片段 ${chunks} 条`);
    const draft = pickAnswer(question).replace(/\n/g, '\n');
    trace.push('step4 已生成草稿，等待人工审核');
    const ticket = {
      ticketId, question, category, draftAnswer: draft,
      status: 'PENDING_REVIEW', trace
    };
    store.tickets.unshift(ticket);
    return JSON.parse(JSON.stringify(ticket));
  }

  async function getTicket(ticketId) {
    await sleep(120);
    const ticket = store.tickets.find(t => t.ticketId === ticketId);
    if (!ticket) throw new Error('工单不存在: ' + ticketId);
    return JSON.parse(JSON.stringify(ticket));
  }

  async function reviewTicket({ ticketId, approved, reviewer, comment }) {
    await sleep(520);
    const ticket = store.tickets.find(t => t.ticketId === ticketId);
    if (!ticket) throw new Error('工单不存在: ' + ticketId);
    const trace = ticket.trace.slice();
    trace.push(`step5 审核人 ${reviewer} ${approved ? '通过' : '驳回'}${comment ? '，意见: ' + comment : ''}`);
    ticket.status = approved ? 'APPROVED' : 'REJECTED';
    ticket.trace = trace;
    return JSON.parse(JSON.stringify(ticket));
  }

  /* ---------- 审计 ---------- */

  async function audit({ limit }) {
    await sleep(220);
    return JSON.parse(JSON.stringify(store.audits.slice(0, limit)));
  }

  /* ---------- 知识库 ---------- */

  function bigrams(text) {
    const clean = (text || '').replace(/[\s，。、；：！？（）《》【】,.;:!?()\-]/g, '');
    const set = new Set();
    for (let i = 0; i < clean.length - 1; i++) set.add(clean.slice(i, i + 2));
    return set;
  }

  function scoreOf(query, text) {
    const a = bigrams(query);
    const b = bigrams(text);
    let hit = 0;
    a.forEach(g => { if (b.has(g)) hit++; });
    // 少于 2 个二字片段命中视为无关，避免"单字面重合"的噪声进入召回
    if (hit < 2) return 0;
    return Math.min(0.93, 0.52 + hit * 0.045);
  }

  async function ragSearch({ q, tenantId, topK, threshold }) {
    await sleep(430);
    const k = topK || 5;
    const th = (threshold === null || threshold === undefined || isNaN(threshold)) ? 0.5 : threshold;
    const results = [];
    store.docs.filter(d => d.tenantId === tenantId).forEach(doc => {
      doc.text.split('\n').filter(Boolean).forEach((line, i) => {
        const score = scoreOf(q, line);
        if (score >= th) {
          results.push({
            title: doc.title,
            snippet: `《${doc.title}》第${i + 1}段：${line}`,
            score: Math.round(score * 10000) / 10000,
            tenantId: doc.tenantId
          });
        }
      });
    });
    results.sort((x, y) => y.score - x.score);
    return results.slice(0, k);
  }

  async function ragIngest({ title, tenantId, text }) {
    await sleep(900);
    const chunks = Math.max(1, Math.ceil(text.length / 350));
    store.docs.push({ title, tenantId, text });
    return { title, tenantId, chunks };
  }

  async function health() {
    await sleep(120);
    return { status: 'UP' };
  }

  return {
    streamAnswer, gatewayAsk, agentNative, agentReact, multiAgent, ragAsk, reflect,
    listTickets, startTicket, getTicket, reviewTicket,
    audit, ragSearch, ragIngest, health
  };
})();
