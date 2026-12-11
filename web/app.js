/* SITEGUARD · 站点违禁词巡检 — front-end controller
 * 原生 JS，无构建、无外部依赖。所有后端字符串均通过 textContent 渲染。
 */
(function () {
  'use strict';

  var API = {
    system: '/api/system_status',
    categories: '/api/word_categories',
    customWords: '/api/custom_words',
    tasks: '/api/scan_tasks'
  };

  var TIMEOUT_MS = 8000;
  var POLL_MS = 700;
  var QUEUE_POLL_MS = 1000;
  var TOAST_MS = 3000;
  var MAX_LOG_LINES = 6;
  var MAX_SNIPPET_CHARS = 1500;

  var PHASE_ORDER = ['RESOLVING', 'CRAWLING', 'IMAGE_CHECKING', 'LLM_REVIEWING', 'DONE'];
  var PHASE_LABELS = {
    RESOLVING: '解析目标',
    CRAWLING: '抓取扫描',
    IMAGE_CHECKING: '图片识别',
    LLM_REVIEWING: '大模型复核',
    DONE: '完成'
  };

  var RISK_LEVELS = ['HIGH', 'MEDIUM', 'LOW', 'NONE'];
  var RISK_RANK = { HIGH: 0, MEDIUM: 1, LOW: 2, NONE: 3 };
  var RISK_TITLES = {
    HIGH: '高风险 · 发现明确违禁命中',
    MEDIUM: '中风险 · 存在可疑命中',
    LOW: '低风险 · 命中量较小',
    NONE: '未发现违禁内容'
  };

  var CATEGORY_META = {
    GAMBLING: { name: '赌博', risk: 'HIGH' },
    PORN: { name: '色情', risk: 'HIGH' },
    DRUG: { name: '毒品', risk: 'HIGH' },
    FRAUD: { name: '诈骗黑产', risk: 'MEDIUM' },
    CUSTOM: { name: '自定义', risk: 'MEDIUM' }
  };
  var CATEGORY_ORDER = ['GAMBLING', 'PORN', 'DRUG', 'FRAUD', 'CUSTOM'];

  var FIELD_LABELS = {
    TITLE: '标题',
    TEXT: '正文',
    META: 'Meta',
    ALT: '图片 ALT',
    FILENAME: '文件名',
    IMAGE: '图片'
  };

  var LLM_LABELS = {
    CONFIRMED: 'LLM 已确认',
    UNCERTAIN: 'LLM 待复核',
    FALSE_POSITIVE: 'LLM 误报',
    SKIPPED: 'LLM 跳过'
  };

  var VERDICT_LABELS = {
    PROHIBITED: '违规',
    CLEAN: '正常',
    ERROR: '识别失败',
    SKIPPED: '未检查'
  };
  var VERDICT_CLASS = {
    PROHIBITED: 'prohibited',
    CLEAN: 'clean',
    ERROR: 'error',
    SKIPPED: 'skipped'
  };

  var TASK_STATUS_CLASS = {
    RUNNING: 'running',
    SUCCESS: 'success',
    FAILED: 'failed',
    CANCELLED: 'cancelled'
  };
  var TASK_STATUS_LABEL = {
    RUNNING: '运行中',
    SUCCESS: '已完成',
    FAILED: '失败',
    CANCELLED: '已取消'
  };

  var SVG_NS = 'http://www.w3.org/2000/svg';
  var DATA_IMAGE_RE = /^data:image\/(?:png|jpe?g|webp);base64,[A-Za-z0-9+/=\s]+$/i;

  var byId = function (id) { return document.getElementById(id); };

  var els = {
    toasts: byId('toasts'),
    offlineBar: byId('offlineBar'),
    offlineText: byId('offlineText'),
    retryBtn: byId('retryBtn'),
    retryLabel: byId('retryLabel'),
    brandVer: byId('brandVer'),
    statusStrip: byId('statusStrip'),
    dotLlm: byId('dotLlm'),
    valLlm: byId('valLlm'),
    dotVision: byId('dotVision'),
    valVision: byId('valVision'),
    dotVersion: byId('dotVersion'),
    valVersion: byId('valVersion'),
    libMeta: byId('libMeta'),
    scanForm: byId('scanForm'),
    domain: byId('domain'),
    depth: byId('depth'),
    maxPages: byId('maxPages'),
    concurrency: byId('concurrency'),
    swLlm: byId('swLlm'),
    swVision: byId('swVision'),
    swRobots: byId('swRobots'),
    catSummary: byId('catSummary'),
    catSelectAll: byId('catSelectAll'),
    catSelectNone: byId('catSelectNone'),
    categoryList: byId('categoryList'),
    customWordInput: byId('customWordInput'),
    customWordAdd: byId('customWordAdd'),
    customChips: byId('customChips'),
    tasksView: byId('tasksView'),
    taskList: byId('taskList'),
    queueCounts: byId('queueCounts'),
    queueStateTag: byId('queueStateTag'),
    queueRefresh: byId('queueRefresh'),
    queueNote: byId('queueNote'),
    runBack: byId('runBack'),
    resultBack: byId('resultBack'),
    submitBtn: byId('submitBtn'),
    submitLabel: byId('submitLabel'),
    dockHint: byId('dockHint'),
    emptyView: byId('emptyView'),
    emptyStateTag: byId('emptyStateTag'),
    sampleFill: byId('sampleFill'),
    runView: byId('runView'),
    runDomain: byId('runDomain'),
    runMeta: byId('runMeta'),
    runStatus: byId('runStatus'),
    phaseText: byId('phaseText'),
    percentText: byId('percentText'),
    progressBar: byId('progressBar'),
    progressFill: byId('progressFill'),
    phaseRail: byId('phaseRail'),
    cntCrawled: byId('cntCrawled'),
    cntHit: byId('cntHit'),
    cntImages: byId('cntImages'),
    cntLlm: byId('cntLlm'),
    queueMeta: byId('queueMeta'),
    currentUrl: byId('currentUrl'),
    logList: byId('logList'),
    cancelBtn: byId('cancelBtn'),
    cancelLabel: byId('cancelLabel'),
    runExportBtn: byId('runExportBtn'),
    resultView: byId('resultView'),
    resultDomain: byId('resultDomain'),
    resultMeta: byId('resultMeta'),
    resultStatus: byId('resultStatus'),
    riskBanner: byId('riskBanner'),
    riskCode: byId('riskCode'),
    riskTitle: byId('riskTitle'),
    riskSub: byId('riskSub'),
    riskStamp: byId('riskStamp'),
    stHitPages: byId('stHitPages'),
    stHitCount: byId('stHitCount'),
    stPages: byId('stPages'),
    stImages: byId('stImages'),
    stImagesBad: byId('stImagesBad'),
    stDuration: byId('stDuration'),
    categoryBars: byId('categoryBars'),
    pageCount: byId('pageCount'),
    pagesList: byId('pagesList'),
    exportBtn: byId('exportBtn'),
    clearBtn: byId('clearBtn')
  };

  var state = {
    view: 'empty',
    system: null,
    systemLoaded: false,
    defaults: { depth: 2, maxPages: 50, concurrency: 8 },
    categories: [],
    catsLoaded: false,
    catsSeen: new Set(),
    selectedCats: new Set(),
    customWords: [],
    customLoaded: false,
    tasks: [],
    tasksLoaded: false,
    tasksBusy: false,
    tasksTimer: null,
    taskId: null,
    task: null,
    openPages: new Set(),
    pollTimer: null,
    pollInFlight: false,
    pollErrorShown: false,
    submitPending: false,
    cancelPending: false,
    addingWord: false,
    booting: false,
    retrying: false,
    offline: false,
    offlineToastShown: false
  };

  var lastLogSignature = '';
  var lastCurrentUrl = null;

  /* ------------------------------------------------------------- utilities */

  function el(tag, className, text) {
    var node = document.createElement(tag);
    if (className) node.className = className;
    if (text !== undefined && text !== null) node.textContent = String(text);
    return node;
  }

  function clearNode(node) {
    if (!node) return;
    while (node.firstChild) node.removeChild(node.firstChild);
  }

  function setText(node, value) {
    if (!node) return;
    var text = value === undefined || value === null || value === '' ? '—' : String(value);
    if (node.textContent !== text) node.textContent = text;
  }

  function svgIcon(name, extraClass) {
    var svg = document.createElementNS(SVG_NS, 'svg');
    svg.setAttribute('class', 'i' + (extraClass ? ' ' + extraClass : ''));
    svg.setAttribute('aria-hidden', 'true');
    svg.setAttribute('focusable', 'false');
    var use = document.createElementNS(SVG_NS, 'use');
    use.setAttribute('href', '#i-' + name);
    svg.appendChild(use);
    return svg;
  }

  function setBusyBtn(btn, busy) {
    if (!btn) return;
    btn.disabled = !!busy;
    btn.classList.toggle('is-loading', !!busy);
    btn.setAttribute('aria-busy', busy ? 'true' : 'false');
  }

  function clamp(value, min, max) {
    return Math.min(max, Math.max(min, value));
  }

  function numberOrNull(value) {
    if (value === null || value === undefined || value === '') return null;
    var n = Number(value);
    return Number.isFinite(n) ? n : null;
  }

  function intOr(value, fallback) {
    var n = Number(value);
    return Number.isFinite(n) ? Math.max(0, Math.round(n)) : fallback;
  }

  function fmtInt(value) {
    var n = Number(value);
    return Number.isFinite(n) && n >= 0 ? String(Math.round(n)) : '0';
  }

  function parseDate(value) {
    if (typeof value !== 'string' || !value) return null;
    var d = new Date(value);
    return isNaN(d.getTime()) ? null : d;
  }

  function pad2(n) {
    return n < 10 ? '0' + n : String(n);
  }

  function clock(value) {
    var d = parseDate(value);
    if (!d) return '—';
    return pad2(d.getHours()) + ':' + pad2(d.getMinutes()) + ':' + pad2(d.getSeconds());
  }

  function dateClock(value) {
    var d = parseDate(value);
    if (!d) return '—';
    return pad2(d.getMonth() + 1) + '-' + pad2(d.getDate()) + ' ' + pad2(d.getHours()) + ':' + pad2(d.getMinutes());
  }

  function shortId(value) {
    var raw = typeof value === 'string' ? value.replace(/[^a-z0-9]/gi, '') : '';
    return raw ? raw.slice(-6).toUpperCase() : '—';
  }

  function formatDuration(ms) {
    var n = Number(ms);
    if (!Number.isFinite(n) || n < 0) return '—';
    if (n < 1000) return Math.round(n) + ' ms';
    if (n < 60000) return (n / 1000).toFixed(2) + ' s';
    var minutes = Math.floor(n / 60000);
    var seconds = Math.round((n % 60000) / 1000);
    return minutes + 'm ' + seconds + 's';
  }

  function formatUptime(seconds) {
    var n = Number(seconds);
    if (!Number.isFinite(n) || n < 0) return '';
    if (n < 3600) return Math.round(n / 60) + ' MIN';
    return (n / 3600).toFixed(1) + ' H';
  }

  function isTerminal(status) {
    return status === 'SUCCESS' || status === 'FAILED' || status === 'CANCELLED';
  }

  function normalizeStatus(status) {
    var s = typeof status === 'string' ? status.toUpperCase() : '';
    if (s === 'SUCCESS' || s === 'FAILED' || s === 'CANCELLED' || s === 'RUNNING') return s;
    return 'RUNNING';
  }

  function normalizeRisk(value, fallback) {
    var v = typeof value === 'string' ? value.toUpperCase() : '';
    return RISK_LEVELS.indexOf(v) >= 0 ? v : (fallback || 'NONE');
  }

  function riskClass(level) {
    return 'risk-' + String(level || 'NONE').toLowerCase();
  }

  function riskDot(level) {
    return String(level || 'NONE').toLowerCase();
  }

  function categoryRisk(category) {
    var meta = CATEGORY_META[category];
    return meta ? meta.risk : 'NONE';
  }

  function categoryLabel(category, fallback) {
    var meta = CATEGORY_META[category];
    if (meta && meta.name) return meta.name;
    return fallback || category || '未知分类';
  }

  function escapeRegExp(text) {
    return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
  }

  function uniqueWords(list) {
    var seen = new Set();
    var out = [];
    list.forEach(function (word) {
      if (typeof word !== 'string') return;
      var value = word.trim();
      if (!value || seen.has(value)) return;
      seen.add(value);
      out.push(value);
    });
    out.sort(function (a, b) { return b.length - a.length; });
    return out;
  }

  function truncateText(text, limit) {
    if (text.length <= limit) return text;
    return text.slice(0, limit) + '…';
  }

  /* ------------------------------------------------------------------ toast */

  function toast(kind, message) {
    if (!els.toasts) return;
    var text = typeof message === 'string' && message.trim() ? message.trim() : '操作失败';
    text = truncateText(text, 240);
    var box = el('div', 'toast toast-' + (kind || 'info'));
    box.setAttribute('role', kind === 'error' ? 'alert' : 'status');
    box.appendChild(el('span', 'toast-dot'));
    box.appendChild(el('span', 'toast-msg', text));
    els.toasts.appendChild(box);
    while (els.toasts.children.length > 3) {
      els.toasts.removeChild(els.toasts.firstElementChild);
    }
    window.setTimeout(function () {
      box.classList.add('is-out');
      window.setTimeout(function () {
        if (box.parentNode) box.parentNode.removeChild(box);
      }, 220);
    }, TOAST_MS);
  }

  function markOffline() {
    state.offline = true;
    document.body.classList.add('is-offline');
    if (els.offlineBar) els.offlineBar.hidden = false;
    if (!state.offlineToastShown) {
      state.offlineToastShown = true;
      toast('error', '后端服务不可达 · 已启用 8s 超时保护，表单仍可编辑');
    }
  }

  function markOnline() {
    if (!state.offline) return;
    state.offline = false;
    state.offlineToastShown = false;
    document.body.classList.remove('is-offline');
    if (els.offlineBar) els.offlineBar.hidden = true;
  }

  function handleError(err, fallback) {
    if (err && err.offline) {
      markOffline();
      return;
    }
    var message = err && (err.userTip || err.message);
    toast('error', message || fallback || '请求失败');
  }

  function makeApiError(tip, message, status, offline) {
    var error = new Error(tip || message || '请求失败');
    error.userTip = tip || message || '请求失败';
    error.serverMessage = message || '';
    error.status = status || 0;
    error.offline = !!offline;
    return error;
  }

  /* -------------------------------------------------------------------- api */

  function api(url, options) {
    var opts = options || {};
    var controller = new AbortController();
    var timer = window.setTimeout(function () {
      try { controller.abort(); } catch (ignore) { /* noop */ }
    }, TIMEOUT_MS);

    var init = {
      method: opts.method || 'GET',
      headers: { Accept: 'application/json' },
      cache: 'no-store',
      credentials: 'omit',
      signal: controller.signal
    };
    if (opts.body !== undefined) {
      init.headers['Content-Type'] = 'application/json';
      init.body = JSON.stringify(opts.body);
    }

    var response;
    var text = '';
    var request = fetch(url, init).then(function (res) {
      response = res;
      if (res.status === 204) return '';
      return res.text();
    }).then(function (body) {
      text = body || '';
    });

    return request.then(function () {
      window.clearTimeout(timer);
      markOnline();
      if (response.status === 204) return {};
      var payload = null;
      if (text) {
        try { payload = JSON.parse(text); } catch (ignore) { payload = null; }
      }
      var ok = response.ok && payload && payload.code === '00000';
      if (!ok) {
        var message = payload && typeof payload.message === 'string' && payload.message
          ? payload.message
          : 'HTTP ' + response.status;
        var tip = payload && typeof payload.userTip === 'string' && payload.userTip
          ? payload.userTip
          : message;
        throw makeApiError(tip, message, response.status, false);
      }
      return payload.data === undefined ? {} : payload.data;
    }, function (err) {
      window.clearTimeout(timer);
      var aborted = err && err.name === 'AbortError';
      throw makeApiError(
        aborted ? '请求超时（8s）：后端未响应' : '无法连接后端服务，请确认服务已启动',
        aborted ? 'timeout' : 'network',
        0,
        true
      );
    });
  }

  /* --------------------------------------------------------------- render: system */

  function applyDefaultField(input, value) {
    if (!input) return;
    input.placeholder = '默认 ' + value;
    var current = String(input.value || '').trim();
    if (!current || Number(current) === 0) input.value = String(value);
  }

  function renderSystem() {
    var system = state.system || {};
    var version = typeof system.version === 'string' ? system.version : '';
    if (els.brandVer) {
      els.brandVer.textContent = version ? 'v' + version : '';
      els.brandVer.title = version ? 'SITEGUARD ' + version : '';
    }

    var llmOn = system.llmEnabled === true;
    var visionOn = system.visionEnabled === true;
    if (els.dotLlm) els.dotLlm.className = 'dot ' + (llmOn ? 'on' : 'off');
    if (els.dotVision) els.dotVision.className = 'dot ' + (visionOn ? 'on' : 'off');
    setText(els.valLlm, llmOn ? '在线' : '未启用');
    setText(els.valVision, visionOn ? '在线' : '未启用');
    if (els.valLlm) els.valLlm.title = typeof system.llmModel === 'string' ? 'MODEL ' + system.llmModel : '';

    if (els.dotVersion) els.dotVersion.className = 'dot ' + (system.status === 'UP' ? 'on' : 'off');
    setText(els.valVersion, version || (system.status === 'UP' ? 'UP' : '未连接'));
    if (els.valVersion) {
      var up = formatUptime(system.uptimeSeconds);
      els.valVersion.title = up ? 'UPTIME ' + up : '';
    }

    var wordCount = intOr(system.wordCount, 0);
    var catCount = intOr(system.categoryCount, 0);
    var parts = ['词库 ' + wordCount + ' 条', catCount + ' 分类'];
    if (typeof system.llmModel === 'string' && system.llmModel) parts.push('LLM ' + system.llmModel);
    setText(els.libMeta, state.systemLoaded ? parts.join(' · ') : '后端未连接 · 系统状态未知');

    var defaults = system.crawlDefault && typeof system.crawlDefault === 'object' ? system.crawlDefault : {};
    state.defaults = {
      depth: intOr(defaults.depth, 2) || 2,
      maxPages: intOr(defaults.maxPages, 50) || 50,
      concurrency: intOr(defaults.concurrency, 8) || 8
    };
    applyDefaultField(els.depth, state.defaults.depth);
    applyDefaultField(els.maxPages, state.defaults.maxPages);
    applyDefaultField(els.concurrency, state.defaults.concurrency);
  }

  /* ----------------------------------------------------------- render: categories */

  function mergeCategorySelection(list) {
    var keys = list.map(function (cat) { return cat.category; });
    if (!state.catsLoaded) {
      state.selectedCats = new Set(keys);
      state.catsSeen = new Set(keys);
      state.catsLoaded = true;
      return;
    }
    var seen = state.catsSeen || new Set();
    keys.forEach(function (key) {
      if (!seen.has(key)) state.selectedCats.add(key);
      seen.add(key);
    });
    Array.from(state.selectedCats).forEach(function (key) {
      if (keys.indexOf(key) === -1) state.selectedCats.delete(key);
    });
    state.catsSeen = seen;
    state.catsLoaded = true;
  }

  function buildCategoryCard(cat) {
    var risk = normalizeRisk(cat.riskLevel, categoryRisk(cat.category));
    var name = typeof cat.name === 'string' && cat.name ? cat.name : categoryLabel(cat.category);
    var words = Array.isArray(cat.words) ? cat.words.filter(function (w) {
      return w && typeof w.word === 'string' && w.word;
    }) : [];
    var selected = state.selectedCats.has(cat.category);

    var card = el('div', 'cat' + (selected ? '' : ' is-off'));
    var row = el('div', 'cat-row');

    var cbLabel = el('label', 'cb');
    cbLabel.title = (selected ? '取消' : '全选') + '「' + name + '」分类';
    var cb = document.createElement('input');
    cb.type = 'checkbox';
    cb.checked = selected;
    cb.setAttribute('data-category', cat.category);
    cb.setAttribute('aria-label', '选择分类 ' + name);
    cbLabel.appendChild(cb);
    var cbBox = el('span', 'cb-box');
    cbBox.appendChild(svgIcon('check'));
    cbLabel.appendChild(cbBox);
    row.appendChild(cbLabel);

    var main = el('button', 'cat-main');
    main.type = 'button';
    main.setAttribute('aria-expanded', 'false');
    main.setAttribute('aria-label', '展开分类 ' + name);
    main.appendChild(el('span', 'cat-risk dot ' + riskDot(risk)));
    main.appendChild(el('span', 'cat-name', name));
    main.appendChild(el('span', 'cat-count mono', words.length + ' 词'));
    main.appendChild(svgIcon('chevron', 'chev'));
    row.appendChild(main);
    card.appendChild(row);

    var body = el('div', 'cat-body');
    var inner = el('div', 'cat-body-inner');
    var wordBox = el('div', 'cat-words');
    if (!words.length) {
      wordBox.appendChild(el('span', 'cat-empty', '该分类暂无词条'));
    } else {
      words.forEach(function (item) {
        var word = typeof item.word === 'string' ? item.word : '';
        var aliasCount = intOr(item.aliasCount, Array.isArray(item.aliases) ? item.aliases.length : 0);
        var chip = el('span', 'word-chip');
        chip.appendChild(el('span', '', word));
        if (aliasCount > 0) {
          var alias = el('span', 'alias', '+' + aliasCount);
          alias.title = '别名 ' + aliasCount + ' 个';
          chip.appendChild(alias);
        }
        var aliases = Array.isArray(item.aliases) ? item.aliases.filter(function (a) { return typeof a === 'string'; }) : [];
        chip.title = aliases.length ? word + '\n别名：' + aliases.join('、') : word;
        wordBox.appendChild(chip);
      });
    }
    inner.appendChild(wordBox);
    body.appendChild(inner);
    card.appendChild(body);
    return card;
  }

  function renderCategories() {
    clearNode(els.categoryList);
    var ordered = state.categories.slice().sort(function (a, b) {
      var ai = CATEGORY_ORDER.indexOf(a.category);
      var bi = CATEGORY_ORDER.indexOf(b.category);
      ai = ai === -1 ? 99 : ai;
      bi = bi === -1 ? 99 : bi;
      return ai - bi;
    });
    if (!ordered.length) {
      els.categoryList.appendChild(el('div', 'cat-empty', '暂无内置词库数据'));
    } else {
      ordered.forEach(function (cat) {
        els.categoryList.appendChild(buildCategoryCard(cat));
      });
    }
    els.categoryList.setAttribute('aria-busy', 'false');
    syncCategoriesUI();
  }

  function syncCategoriesUI() {
    var total = state.categories.length;
    var selected = state.selectedCats.size;
    setText(els.catSummary, total
      ? (selected === total ? '全部 ' + total + ' 类' : '已选 ' + selected + '/' + total)
      : '—');

    if (els.categoryList) {
      Array.prototype.forEach.call(els.categoryList.querySelectorAll('input[data-category]'), function (cb) {
        var key = cb.getAttribute('data-category');
        var on = state.selectedCats.has(key);
        if (cb.checked !== on) cb.checked = on;
        var card = cb.closest('.cat');
        if (card) card.classList.toggle('is-off', !on);
        var label = cb.closest('.cb');
        if (label) label.title = (on ? '取消' : '全选') + '该分类';
      });
    }
    if (els.catSelectAll) els.catSelectAll.disabled = !total || selected === total;
    if (els.catSelectNone) els.catSelectNone.disabled = !total || selected === 0;
  }

  function selectAllCategories(on) {
    if (!state.categories.length) return;
    state.categories.forEach(function (cat) {
      if (on) state.selectedCats.add(cat.category);
      else state.selectedCats.delete(cat.category);
    });
    syncCategoriesUI();
  }

  /* ------------------------------------------------------------- render: custom */

  function renderCustomChips() {
    clearNode(els.customChips);
    if (!state.customWords.length) {
      els.customChips.appendChild(el('span', 'chips-empty', '暂无额外词（可选）'));
      return;
    }
    state.customWords.forEach(function (item) {
      var word = item && typeof item.word === 'string' ? item.word : '';
      if (!word) return;
      var chip = el('span', 'chip');
      var label = el('span', 'chip-word', word);
      label.title = word + (item.category ? ' · ' + categoryLabel(item.category, item.category) : '');
      chip.appendChild(label);
      var remove = el('button', 'chip-x');
      remove.type = 'button';
      remove.setAttribute('aria-label', '删除词条 ' + word);
      remove.title = '删除「' + word + '」';
      remove.setAttribute('data-word', word);
      remove.appendChild(svgIcon('x'));
      chip.appendChild(remove);
      els.customChips.appendChild(chip);
    });
  }

/* -------------------------------------------------------------- render: tasks */

  function taskPercent(task) {
    return clamp(intOr(task && task.percent, 0), 0, 100);
  }

  function queueHasRunning() {
    return state.tasks.some(function (task) {
      return task && normalizeStatus(task.status) === 'RUNNING';
    });
  }

  function renderQueueMeta() {
    var running = state.tasks.filter(function (task) {
      return task && normalizeStatus(task.status) === 'RUNNING';
    }).length;
    if (els.queueCounts) {
      setText(els.queueCounts, state.tasksLoaded
        ? '共 ' + state.tasks.length + ' 个 · 运行中 ' + running
        : '加载中…');
    }
    setStageState(els.queueStateTag, running ? 'live' : 'idle',
      running ? 'RUNNING' : (state.tasks.length ? 'IDLE' : 'EMPTY'));
    if (els.queueNote) {
      els.queueNote.textContent = running
        ? '有任务正在后台运行，进度每秒自动刷新；点击任务查看日志与命中证据'
        : '任务在后台持续运行 · 点击任务查看详情与命中证据';
    }
  }

  function renderTasks() {
    if (!els.taskList) return;
    clearNode(els.taskList);
    if (!state.tasks.length) {
      els.taskList.appendChild(el('div', 'skeleton', state.tasksLoaded ? '暂无任务，点击左侧「开始巡检」创建' : '任务列表加载失败，点击刷新重试'));
      els.taskList.setAttribute('aria-busy', 'false');
      return;
    }
    state.tasks.forEach(function (task) {
      if (!task || typeof task !== 'object' || !task.taskId) return;
      var id = String(task.taskId);
      var status = normalizeStatus(task.status);
      var item = el('div', 'task-item' + (id === state.taskId ? ' is-active' : '') + (status === 'RUNNING' ? ' is-running' : ''));
      item.setAttribute('data-task-id', id);

      var main = el('div', 'task-item-main');
      var chip = el('span', 'task-status-pill ' + (TASK_STATUS_CLASS[status] || 'running'));
      if (status === 'RUNNING') chip.appendChild(el('span', 'task-status-dot'));
      chip.appendChild(document.createTextNode(TASK_STATUS_LABEL[status] || status));
      main.appendChild(chip);
      main.appendChild(el('span', 'task-item-domain', typeof task.domain === 'string' && task.domain ? task.domain : '—'));
      main.appendChild(el('span', 'task-item-id mono', shortId(id)));
      item.appendChild(main);

      var meta = [];
      var when = dateClock(task.startedAt);
      if (when !== '—') meta.push(when);
      if (status === 'RUNNING' && typeof task.phase === 'string' && task.phase) {
        meta.push('阶段 ' + (PHASE_LABELS[task.phase.toUpperCase()] || task.phase));
      }
      meta.push('抓取 ' + fmtInt(task.crawledPages) + ' 页');
      meta.push('命中 ' + fmtInt(task.hitPages) + ' 页 / ' + fmtInt(task.hitCount) + ' 处');
      item.appendChild(el('div', 'task-item-meta mono', meta.join(' · ')));

      if (status === 'RUNNING') {
        var progress = el('div', 'task-item-progress');
        var bar = el('div', 'task-item-bar');
        var fill = el('div', 'task-item-bar-fill');
        fill.style.width = taskPercent(task) + '%';
        bar.appendChild(fill);
        progress.appendChild(bar);
        progress.appendChild(el('span', 'task-item-pct mono', taskPercent(task) + '%'));
        item.appendChild(progress);
      }

      var actions = el('div', 'task-item-actions');
      var view = el('button', 'btn btn-sm', '查看');
      view.type = 'button';
      view.setAttribute('data-task-action', 'view');
      view.setAttribute('data-task-id', id);
      actions.appendChild(view);
      if (status === 'RUNNING') {
        var stop = el('button', 'btn btn-sm btn-danger', '取消');
        stop.type = 'button';
        stop.setAttribute('data-task-action', 'cancel');
        stop.setAttribute('data-task-id', id);
        actions.appendChild(stop);
      } else if (status === 'SUCCESS') {
        var report = el('button', 'btn btn-sm btn-ghost', '报告');
        report.type = 'button';
        report.setAttribute('data-task-action', 'report');
        report.setAttribute('data-task-id', id);
        actions.appendChild(report);
      }
      item.appendChild(actions);
      els.taskList.appendChild(item);
    });
    els.taskList.setAttribute('aria-busy', 'false');
  }

    /* ------------------------------------------------------------- render: helpers */

  function showView(name) {
    state.view = name;
    if (els.emptyView) els.emptyView.hidden = name !== 'empty';
    if (els.tasksView) els.tasksView.hidden = name !== 'tasks';
    if (els.runView) els.runView.hidden = name !== 'run';
    if (els.resultView) els.resultView.hidden = name !== 'result';
  }

  function setStageState(node, tone, text) {
    if (!node) return;
    node.className = tone === 'idle'
      ? 'stage-state is-idle mono'
      : 'stage-state ' + tone + ' mono';
    node.textContent = String(text || '');
  }

  function setPercent(value) {
    var percent = clamp(Math.round(Number(value) || 0), 0, 100);
    if (els.progressFill) els.progressFill.style.width = percent + '%';
    if (els.progressBar) {
      els.progressBar.setAttribute('aria-valuenow', String(percent));
      els.progressBar.setAttribute('aria-valuetext', percent + '%');
    }
    setText(els.percentText, String(percent));
  }

  function resetProgress() {
    if (!els.progressFill) return;
    els.progressFill.style.transition = 'none';
    els.progressFill.style.width = '0%';
    var reflow = els.progressFill.offsetWidth;
    els.progressFill.style.removeProperty('transition');
    if (reflow < 0) { /* keep linter quiet */ }
    setPercent(0);
  }

  function renderRail(phase, terminal) {
    if (!els.phaseRail) return;
    var activeIndex = PHASE_ORDER.indexOf(phase);
    Array.prototype.forEach.call(els.phaseRail.querySelectorAll('.rail-step'), function (step) {
      step.classList.remove('is-done', 'is-active');
      var stepPhase = step.getAttribute('data-phase');
      var stepIndex = PHASE_ORDER.indexOf(stepPhase);
      if (terminal) {
        step.classList.add('is-done');
      } else if (stepIndex !== -1 && stepIndex < activeIndex) {
        step.classList.add('is-done');
      } else if (stepIndex === activeIndex) {
        step.classList.add('is-active');
      }
    });
  }

  function setCurrentUrl(value) {
    if (!els.currentUrl) return;
    var text = typeof value === 'string' && value ? value : '—';
    if (lastCurrentUrl === text) return;
    lastCurrentUrl = text;
    els.currentUrl.textContent = text;
    els.currentUrl.classList.remove('is-ticker');
    els.currentUrl.style.removeProperty('--shift');
    els.currentUrl.style.removeProperty('--ticker-duration');

    window.requestAnimationFrame(function () {
      var win = els.currentUrl.parentElement;
      if (!win || !els.currentUrl.isConnected) return;
      var overflow = els.currentUrl.scrollWidth - win.clientWidth;
      if (overflow <= 6) return;
      var seconds = clamp(overflow / 45, 6, 18);
      els.currentUrl.style.setProperty('--shift', String(-(overflow + 4)) + 'px');
      els.currentUrl.style.setProperty('--ticker-duration', seconds.toFixed(1) + 's');
      els.currentUrl.classList.add('is-ticker');
    });
  }

  function updateCounters(progress) {
    var p = progress && typeof progress === 'object' ? progress : {};
    setText(els.cntCrawled, fmtInt(p.crawledPages));
    setText(els.cntHit, fmtInt(p.hitPages));
    setText(els.cntImages, fmtInt(p.imagesChecked));
    setText(els.cntLlm, fmtInt(p.llmCalls));
    setText(els.queueMeta,
      'QUEUED ' + fmtInt(p.queuedPages) +
      ' · FAILED ' + fmtInt(p.failedPages) +
      ' · PAGES ' + fmtInt(p.crawledPages));
  }

  function updateLogs(logs) {
    if (!els.logList) return;
    var all = Array.isArray(logs) ? logs.filter(function (line) { return typeof line === 'string' && line; }) : [];
    var tail = all.slice(-MAX_LOG_LINES);
    var signature = tail.join('\n');
    if (signature === lastLogSignature) return;
    lastLogSignature = signature;

    clearNode(els.logList);
    if (!tail.length) {
      els.logList.appendChild(el('div', 'log-empty', '等待日志输出…'));
      return;
    }
    tail.forEach(function (line, index) {
      var text = truncateText(line, 600);
      var lineClass = 'log-line';
      if (/(error|错误|失败|异常|exception|timeout|超时|不可达)/i.test(text)) lineClass += ' err';
      else if (/(warn|警告|注意|重试|retry)/i.test(text)) lineClass += ' warn';
      var row = el('div', lineClass);
      row.appendChild(el('span', 'log-no', pad2(index + 1)));
      row.appendChild(el('span', 'log-text', text));
      els.logList.appendChild(row);
    });
    els.logList.scrollTop = els.logList.scrollHeight;
  }

  function updateProgress(task) {
    var progress = task.progress && typeof task.progress === 'object' ? task.progress : {};
    var status = normalizeStatus(task.status);
    var terminal = isTerminal(status);
    var phase = typeof progress.phase === 'string' && progress.phase
      ? progress.phase.toUpperCase()
      : (terminal ? 'DONE' : 'RESOLVING');
    var percent = terminal ? 100 : clamp(Math.round(Number(progress.percent) || 0), 0, 100);

    setPercent(percent);
    setText(els.phaseText, PHASE_LABELS[phase] || phase);
    renderRail(phase, terminal);
    updateCounters(progress);
    setCurrentUrl(typeof progress.currentUrl === 'string' ? progress.currentUrl : '');
  }

  /* -------------------------------------------------------------- render: result */

  function summarize(task) {
    var summary = task.summary && typeof task.summary === 'object' ? task.summary : {};
    var progress = task.progress && typeof task.progress === 'object' ? task.progress : {};
    var pages = Array.isArray(task.pages) ? task.pages.filter(function (p) { return p && typeof p === 'object'; }) : [];

    var hitsFromPages = 0;
    var imagesFromPages = 0;
    var prohibitedFromPages = 0;
    var aggregated = new Map();

    pages.forEach(function (page) {
      var pageHits = Array.isArray(page.hits) ? page.hits : [];
      hitsFromPages += intOr(page.hitCount, pageHits.length);
      var pageImages = Array.isArray(page.images) ? page.images : [];
      imagesFromPages += intOr(page.imageCount, pageImages.length);
      pageImages.forEach(function (image) {
        if (image && typeof image.verdict === 'string' && image.verdict.toUpperCase() === 'PROHIBITED') {
          prohibitedFromPages += 1;
        }
      });
      pageHits.forEach(function (hit) {
        if (!hit || typeof hit !== 'object') return;
        var key = typeof hit.category === 'string' && hit.category ? hit.category : 'CUSTOM';
        var current = aggregated.get(key);
        if (!current) {
          current = {
            category: key,
            name: categoryLabel(key, hit.categoryName),
            hitCount: 0
          };
          aggregated.set(key, current);
        }
        current.hitCount += 1;
      });
    });

    var stats = Array.isArray(summary.categoryStats)
      ? summary.categoryStats.filter(function (s) { return s && typeof s.category === 'string'; })
      : [];
    if (!stats.length) stats = Array.from(aggregated.values());

    var durationMs = numberOrNull(task.durationMs);
    if (durationMs === null) {
      var started = parseDate(task.startedAt);
      var finished = parseDate(task.finishedAt);
      if (started && finished) durationMs = finished.getTime() - started.getTime();
    }

    return {
      level: normalizeRisk(summary.riskLevel),
      hitPages: intOr(summary.hitPages, pages.filter(function (p) { return intOr(p.hitCount, 0) > 0; }).length),
      hitCount: intOr(summary.hitCount, hitsFromPages),
      pagesScanned: intOr(summary.pagesScanned, intOr(progress.crawledPages, pages.length)),
      imagesChecked: intOr(summary.imagesChecked, intOr(progress.imagesChecked, imagesFromPages)),
      imagesProhibited: intOr(summary.imagesProhibited, prohibitedFromPages),
      categoryStats: stats,
      durationMs: durationMs
    };
  }

  function renderCategoryBars(stats) {
    if (!els.categoryBars) return;
    clearNode(els.categoryBars);
    var items = Array.isArray(stats) ? stats.slice() : [];
    if (!items.length) {
      els.categoryBars.appendChild(el('p', 'cat-bars-empty', '暂无分类命中数据'));
      return;
    }
    items.sort(function (a, b) {
      return intOr(b.hitCount, 0) - intOr(a.hitCount, 0);
    });
    var max = 1;
    items.forEach(function (item) {
      max = Math.max(max, intOr(item.hitCount, 0));
    });
    items.forEach(function (item) {
      var risk = categoryRisk(item.category);
      var count = intOr(item.hitCount, 0);
      var row = el('div', 'cat-bar cat-' + riskDot(risk));
      var name = el('div', 'cat-bar-name');
      name.appendChild(el('span', 'dot ' + riskDot(risk)));
      var label = el('span', 'cat-bar-label', categoryLabel(item.category, item.name));
      label.title = categoryLabel(item.category, item.name);
      name.appendChild(label);
      var track = el('div', 'bar-track');
      var fill = el('div', 'bar-fill');
      track.appendChild(fill);
      row.appendChild(name);
      row.appendChild(track);
      row.appendChild(el('div', 'cat-bar-val mono', fmtInt(count)));
      els.categoryBars.appendChild(row);

      var width = count > 0 ? Math.max(3, Math.round(count / max * 100)) : 0;
      window.requestAnimationFrame(function () {
        fill.style.width = width + '%';
      });
    });
  }

  function renderResult(task) {
    var summary = summarize(task);
    var status = normalizeStatus(task.status);
    var level = summary.level;

    if (els.riskBanner) els.riskBanner.className = 'risk-banner ' + riskClass(level);
    setText(els.riskCode, level);
    setText(els.riskTitle, RISK_TITLES[level] || RISK_TITLES.NONE);

    var subParts = [];
    if (status === 'FAILED') subParts.push('任务失败，以下为已产生的部分结果');
    if (status === 'CANCELLED') subParts.push('任务已取消，以下为已产生的部分结果');
    if (level === 'NONE') {
      subParts.push('未命中违禁词');
      subParts.push('已扫描 ' + fmtInt(summary.pagesScanned) + ' 页');
      subParts.push('已检查 ' + fmtInt(summary.imagesChecked) + ' 张图片');
    } else {
      subParts.push(fmtInt(summary.hitPages) + ' 个页面命中，共 ' + fmtInt(summary.hitCount) + ' 处');
      subParts.push('已扫描 ' + fmtInt(summary.pagesScanned) + ' 页');
      if (summary.imagesProhibited > 0) subParts.push('违禁图片 ' + fmtInt(summary.imagesProhibited) + ' 张');
    }
    setText(els.riskSub, subParts.join(' · '));
    setText(els.riskStamp, shortId(task.taskId) + ' · ' + level + ' · ' + clock(task.finishedAt));

    setText(els.stHitPages, fmtInt(summary.hitPages));
    setText(els.stHitCount, fmtInt(summary.hitCount));
    setText(els.stPages, fmtInt(summary.pagesScanned));
    setText(els.stImages, fmtInt(summary.imagesChecked));
    setText(els.stImagesBad, fmtInt(summary.imagesProhibited));
    setText(els.stDuration, summary.durationMs === null ? '—' : formatDuration(summary.durationMs));

    renderCategoryBars(summary.categoryStats);
    renderPages(task.taskId, task.pages);
  }

  /* ---------------------------------------------------------------- render: pages */

  function pageRisk(page) {
    var explicit = typeof page.riskLevel === 'string' ? page.riskLevel.toUpperCase() : '';
    if (RISK_LEVELS.indexOf(explicit) !== -1) return explicit;
    var best = 'NONE';
    var hits = Array.isArray(page.hits) ? page.hits : [];
    hits.forEach(function (hit) {
      if (!hit || typeof hit !== 'object') return;
      var risk = categoryRisk(hit.category);
      if (RISK_RANK[risk] < RISK_RANK[best]) best = risk;
    });
    return best;
  }

  function comparePages(a, b) {
    var ra = RISK_RANK[pageRisk(a)];
    var rb = RISK_RANK[pageRisk(b)];
    if (ra !== rb) return ra - rb;
    var ha = intOr(a.hitCount, 0);
    var hb = intOr(b.hitCount, 0);
    if (ha !== hb) return hb - ha;
    return String(a.url || '').localeCompare(String(b.url || ''));
  }

  function renderSnippet(container, snippet, highlightWords, risk) {
    clearNode(container);
    if (typeof snippet !== 'string' || !snippet) {
      container.textContent = '（无命中片段）';
      return;
    }
    var text = truncateText(snippet, MAX_SNIPPET_CHARS);
    var words = uniqueWords(highlightWords);
    if (!words.length) {
      container.textContent = text;
      return;
    }
    var regex;
    try {
      regex = new RegExp(words.map(escapeRegExp).join('|'), 'gi');
    } catch (ignore) {
      container.textContent = text;
      return;
    }

    var fragment = document.createDocumentFragment();
    var index = 0;
    var match;
    var guard = 0;
    while ((match = regex.exec(text)) !== null && guard < 200) {
      guard += 1;
      if (match.index > index) {
        fragment.appendChild(document.createTextNode(text.slice(index, match.index)));
      }
      var mark = document.createElement('mark');
      mark.className = 'mark-' + riskDot(risk);
      mark.textContent = match[0];
      fragment.appendChild(mark);
      index = match.index + match[0].length;
      if (match[0].length === 0) regex.lastIndex += 1;
    }
    if (index < text.length) {
      fragment.appendChild(document.createTextNode(text.slice(index)));
    }
    container.appendChild(fragment);
  }

  function buildHit(hit) {
    var risk = categoryRisk(hit.category);
    var box = el('div', 'hit');
    var head = el('div', 'hit-head');
    var word = typeof hit.word === 'string' && hit.word ? hit.word : '—';
    var chip = el('span', 'chip-word cat-' + riskDot(risk), word);
    chip.title = word;
    head.appendChild(chip);

    var catName = typeof hit.categoryName === 'string' && hit.categoryName
      ? hit.categoryName
      : CATEGORY_META[hit.category] ? CATEGORY_META[hit.category].name : '';
    if (catName) head.appendChild(el('span', 'hit-field', catName));

    var field = typeof hit.field === 'string' ? hit.field.toUpperCase() : '';
    if (FIELD_LABELS[field]) head.appendChild(el('span', 'hit-field', FIELD_LABELS[field]));

    var review = typeof hit.llmReview === 'string' ? hit.llmReview.toUpperCase() : '';
    if (review && review !== 'SKIPPED') {
      head.appendChild(el(
        'span',
        'llm-tag ' + review.toLowerCase().replace(/_/g, '-'),
        LLM_LABELS[review] || review
      ));
    }

    var confidence = numberOrNull(hit.confidence);
    if (confidence !== null && confidence >= 0 && confidence <= 1) {
      head.appendChild(el('span', 'hit-conf mono', 'CONF ' + Math.round(confidence * 100) + '%'));
    }
    box.appendChild(head);

    if (typeof hit.matchedText === 'string' && hit.matchedText) {
      var matched = el('span', 'hit-match mono', 'MATCH · ' + truncateText(hit.matchedText, 120));
      matched.title = hit.matchedText;
      box.appendChild(matched);
      box.appendChild(document.createElement('br'));
    }

    var snippet = el('p', 'snippet');
    var highlight = [hit.word];
    if (typeof hit.matchedText === 'string') highlight.push(hit.matchedText);
    renderSnippet(snippet, hit.snippet, highlight, risk);
    box.appendChild(snippet);

    if (typeof hit.llmReason === 'string' && hit.llmReason) {
      box.appendChild(el('p', 'hit-reason', 'LLM · ' + hit.llmReason));
    }
    return box;
  }

  function isSafeThumbnail(value) {
    return typeof value === 'string' &&
      value.length > 32 &&
      value.length <= 200000 &&
      DATA_IMAGE_RE.test(value);
  }

  function thumbnailPlaceholder(text) {
    var ph = el('span', 'thumb-ph');
    ph.appendChild(svgIcon('image'));
    ph.appendChild(el('span', '', text));
    return ph;
  }

  function buildImage(image) {
    var box = el('div', 'img-item');
    var thumb = el('div', 'thumb');
    var thumbnail = image.thumbnail;
    if (isSafeThumbnail(thumbnail)) {
      var img = document.createElement('img');
      img.src = thumbnail;
      img.alt = typeof image.alt === 'string' && image.alt ? image.alt : '图片证据缩略图';
      img.loading = 'lazy';
      img.decoding = 'async';
      img.referrerPolicy = 'no-referrer';
      img.addEventListener('error', function () {
        clearNode(thumb);
        thumb.appendChild(thumbnailPlaceholder('加载失败'));
      }, { once: true });
      thumb.appendChild(img);
    } else {
      thumb.appendChild(thumbnailPlaceholder('无缩略图'));
    }
    box.appendChild(thumb);

    var meta = el('div', 'img-meta');
    var top = el('div', 'img-top');
    var verdict = typeof image.verdict === 'string' ? image.verdict.toUpperCase() : '';
    top.appendChild(el(
      'span',
      'verdict ' + (VERDICT_CLASS[verdict] || ''),
      VERDICT_LABELS[verdict] || verdict || '未知'
    ));
    var width = Number(image.width);
    var height = Number(image.height);
    if (Number.isFinite(width) && Number.isFinite(height) && width > 0 && height > 0) {
      top.appendChild(el('span', 'mono dim', Math.round(width) + '×' + Math.round(height)));
    }
    meta.appendChild(top);

    var evidence = typeof image.evidence === 'string' && image.evidence
      ? image.evidence
      : (verdict === 'CLEAN' ? '未发现违规特征' : '无识别说明');
    meta.appendChild(el('p', 'evidence', evidence));

    if (typeof image.url === 'string' && image.url) {
      var urlLine = el('p', 'img-url mono', 'URL · ' + image.url);
      urlLine.title = image.url;
      meta.appendChild(urlLine);
    }
    if (typeof image.alt === 'string' && image.alt) {
      var altLine = el('p', 'img-alt', 'ALT · ' + image.alt);
      altLine.title = image.alt;
      meta.appendChild(altLine);
    }
    box.appendChild(meta);
    return box;
  }

  function buildPageCard(page, pageId, index) {
    var risk = pageRisk(page);
    var isOpen = state.openPages.has(pageId);
    var hits = Array.isArray(page.hits) ? page.hits.filter(function (h) { return h && typeof h === 'object'; }) : [];
    var images = Array.isArray(page.images) ? page.images.filter(function (i) { return i && typeof i === 'object'; }) : [];
    var hitCount = intOr(page.hitCount, hits.length);
    var imageCount = intOr(page.imageCount, images.length);

    var card = el('article', 'page-card ' + riskClass(risk) + (isOpen ? ' is-open' : ''));
    card.setAttribute('data-page-id', pageId);

    var bodyId = 'page-body-' + index;
    var head = el('button', 'page-head');
    head.type = 'button';
    head.setAttribute('aria-expanded', isOpen ? 'true' : 'false');
    head.setAttribute('aria-controls', bodyId);
    head.setAttribute('aria-label', '展开页面 ' + (typeof page.url === 'string' ? page.url : ''));
    head.appendChild(el('span', 'page-risk'));

    var urlText = typeof page.url === 'string' && page.url ? page.url : '—';
    var urlNode = el('span', 'page-url mono', urlText);
    urlNode.title = urlText;
    head.appendChild(urlNode);

    var tags = el('span', 'page-tags');
    var http = intOr(page.httpStatus, 0);
    var httpOk = http >= 200 && http < 400;
    tags.appendChild(el('span', 'tag ' + (httpOk ? 'ok' : 'bad'), http > 0 ? 'HTTP ' + http : 'HTTP —'));
    tags.appendChild(el('span', 'tag tag-hit', fmtInt(hitCount) + ' 命中'));
    if (imageCount > 0) tags.appendChild(el('span', 'tag', fmtInt(imageCount) + ' 图'));
    head.appendChild(tags);
    head.appendChild(svgIcon('chevron', 'chev'));
    card.appendChild(head);

    var body = el('div', 'page-body');
    body.id = bodyId;
    var inner = el('div', 'page-body-inner');

    if (typeof page.title === 'string' && page.title.trim()) {
      var title = el('div', 'page-title');
      title.appendChild(el('b', '', '标题 '));
      title.appendChild(document.createTextNode(page.title.trim()));
      inner.appendChild(title);
    }

    if (hits.length) {
      inner.appendChild(el('div', 'sub-head', '命中 ' + hits.length + ' 处'));
      hits.forEach(function (hit) { inner.appendChild(buildHit(hit)); });
    } else if (hitCount > 0) {
      inner.appendChild(el('p', 'hit-reason', '命中计数为 ' + fmtInt(hitCount) + '，后端未返回命中明细。'));
    }

    if (images.length) {
      inner.appendChild(el('div', 'sub-head', '图片证据 ' + images.length + ' 张'));
      images.forEach(function (image) { inner.appendChild(buildImage(image)); });
    } else if (imageCount > 0) {
      inner.appendChild(el('p', 'hit-reason', '图片计数为 ' + fmtInt(imageCount) + '，后端未返回图片明细。'));
    }

    if (!hits.length && !images.length && hitCount === 0 && imageCount === 0) {
      inner.appendChild(el('p', 'hit-reason', '该页面无展开明细。'));
    }

    body.appendChild(inner);
    card.appendChild(body);
    return card;
  }

  function renderPages(taskId, pages) {
    if (!els.pagesList) return;
    clearNode(els.pagesList);
    var list = Array.isArray(pages) ? pages.filter(function (p) {
      return p && typeof p === 'object';
    }).slice().sort(comparePages) : [];

    setText(els.pageCount, fmtInt(list.length) + ' PAGES');

    if (!list.length) {
      var empty = el('div', 'pages-empty');
      empty.appendChild(svgIcon('shield'));
      empty.appendChild(el('div', '', '本次巡检未发现命中页面'));
      empty.appendChild(el('div', 'pages-empty-sub', '风险计数为 0，可继续核验日志与图片识别结果'));
      els.pagesList.appendChild(empty);
      return;
    }

    list.forEach(function (page, index) {
      var rawId = page.pageId;
      var pageId = rawId !== undefined && rawId !== null && String(rawId)
        ? String(rawId)
        : 'auto-' + index + '-' + String(page.url || '');
      els.pagesList.appendChild(buildPageCard(page, pageId, index));
    });
  }

  /* --------------------------------------------------------------- submit state */

  function updateSubmitState() {
    var running = !!(state.taskId && state.task && !isTerminal(normalizeStatus(state.task.status)));
    var busy = state.submitPending;
    if (els.submitBtn) {
      els.submitBtn.disabled = busy || running;
      els.submitBtn.classList.toggle('is-loading', busy);
      els.submitBtn.setAttribute('aria-busy', busy ? 'true' : 'false');
    }
    setText(els.submitLabel, busy ? '提交中' : running ? '巡检进行中' : '开始巡检');

    var canCancel = !!state.taskId && !(state.task && isTerminal(normalizeStatus(state.task.status)));
    if (els.cancelBtn) {
      els.cancelBtn.disabled = !canCancel || state.cancelPending;
      els.cancelBtn.classList.toggle('is-loading', state.cancelPending);
    }
    if (els.cancelLabel) els.cancelLabel.textContent = state.cancelPending ? '取消中' : '取消任务';
    if (els.runExportBtn) {
      els.runExportBtn.disabled = !(state.task && isTerminal(normalizeStatus(state.task.status)));
      els.runExportBtn.title = '巡检结束后可导出 JSON';
    }
    if (els.exportBtn) els.exportBtn.disabled = !state.taskId;
  }

  /* -------------------------------------------------------------- task lifecycle */

  function startPolling() {
    stopPolling();
    if (!state.taskId) return;
    state.pollTimer = window.setInterval(function () { pollTick(); }, POLL_MS);
  }

  function stopPolling() {
    if (state.pollTimer !== null) {
      window.clearInterval(state.pollTimer);
      state.pollTimer = null;
    }
  }

  function applyTask(task) {
    if (!task || typeof task !== 'object') return;
    var id = typeof task.taskId === 'string' && task.taskId ? task.taskId : state.taskId;
    if (!id) return;
    if (state.taskId !== id) {
      state.taskId = id;
      state.openPages = new Set();
    }
    state.task = task;
    var status = normalizeStatus(task.status);
    var domain = typeof task.domain === 'string' && task.domain ? task.domain : '—';
    var meta = 'TASK ' + shortId(id) + ' · START ' + clock(task.startedAt);
    var durationValue = numberOrNull(task.durationMs);
    if (durationValue === null) {
      var startedAt = parseDate(task.startedAt);
      var finishedAt = parseDate(task.finishedAt);
      if (startedAt && finishedAt) durationValue = finishedAt.getTime() - startedAt.getTime();
    }

    setText(els.runDomain, domain);
    setText(els.resultDomain, domain);
    setText(els.runMeta, meta);
    setText(els.resultMeta, meta + ' · DURATION ' + (durationValue === null ? '—' : formatDuration(durationValue)));

    updateProgress(task);
    updateLogs(task.logs);

    if (isTerminal(status)) {
      stopPolling();
      if (els.runView) els.runView.classList.remove('is-running');
      showView('result');
      setStageState(els.resultStatus, status === 'SUCCESS' ? 'ok' : status === 'FAILED' ? 'bad' : 'muted', status);
      renderResult(task);
      updateSubmitState();
    } else {
      showView('run');
      if (els.runView) els.runView.classList.add('is-running');
      setStageState(els.runStatus, 'live', status);
      updateSubmitState();
    }
  }

  function safeApplyTask(task) {
    try {
      applyTask(task);
    } catch (err) {
      handleError(err, '任务数据渲染失败');
      updateSubmitState();
    }
  }

  function pollTick() {
    if (!state.taskId || state.pollInFlight || document.hidden) return;
    var requestId = state.taskId;
    state.pollInFlight = true;
    api(API.tasks + '/' + encodeURIComponent(requestId)).then(function (data) {
      if (state.taskId !== requestId) return;
      if (!data || typeof data !== 'object' || !data.status) return;
      safeApplyTask(data);
      state.pollErrorShown = false;
      if (isTerminal(normalizeStatus(data.status))) {
        var status = normalizeStatus(data.status);
        toast(status === 'SUCCESS' ? 'ok' : 'info',
          status === 'SUCCESS' ? '巡检完成，已生成报告' : status === 'CANCELLED' ? '任务已取消' : '巡检结束（失败）');
        void loadTasks(true).catch(function () { /* silent */ });
      }
    }).catch(function (err) {
      if (state.taskId !== requestId) return;
      if (!state.pollErrorShown) {
        state.pollErrorShown = true;
        handleError(err, '轮询任务状态失败');
      } else if (err && err.offline) {
        markOffline();
      }
      if (err && (err.status === 404 || err.status === 409)) {
        stopPolling();
        setStageState(els.runStatus, 'bad', 'ERROR');
      }
    }).finally(function () {
      state.pollInFlight = false;
    });
  }

  function openTask(taskId, domainHint) {
    if (!taskId || state.submitPending) return Promise.resolve();
    stopPolling();
    var switching = state.taskId !== taskId;
    if (switching) {
      state.openPages = new Set();
    }
    state.taskId = taskId;
    state.task = null;
    state.pollErrorShown = false;
    lastLogSignature = '';
    lastCurrentUrl = null;

    setText(els.runDomain, domainHint || '—');
    setText(els.runMeta, 'TASK ' + shortId(taskId) + ' · 正在读取任务…');
    setStageState(els.runStatus, 'live', 'FETCH');
    setText(els.phaseText, '读取任务');
    resetProgress();
    renderRail('', false);
    updateCounters({});
    setCurrentUrl('');
    clearNode(els.logList);
    els.logList.appendChild(el('div', 'log-empty', '正在读取任务详情…'));
    showView('run');
    if (els.runView) els.runView.classList.remove('is-running');
    updateSubmitState();
    renderTasks();

    return api(API.tasks + '/' + encodeURIComponent(taskId)).then(function (data) {
      if (state.taskId !== taskId) return;
      if (!data || typeof data !== 'object' || !data.taskId) {
        throw makeApiError('任务数据缺失', 'invalid task payload', 200, false);
      }
      safeApplyTask(data);
      if (!isTerminal(normalizeStatus(data.status))) {
        startPolling();
      } else {
        void loadTasks(true).catch(function () { /* silent */ });
      }
    }).catch(function (err) {
      if (state.taskId !== taskId) return;
      setStageState(els.runStatus, 'bad', 'ERROR');
      setText(els.runMeta, 'TASK ' + shortId(taskId) + ' · 读取失败');
      updateSubmitState();
      handleError(err, '读取任务失败');
    });
  }

  function cancelTask() {
    var id = state.taskId;
    if (!id || state.cancelPending) return;
    if (state.task && isTerminal(normalizeStatus(state.task.status))) {
      toast('info', '任务已结束，无需取消');
      return;
    }
    state.cancelPending = true;
    updateSubmitState();
    api(API.tasks + '/' + encodeURIComponent(id), { method: 'DELETE' }).then(function () {
      toast('ok', '已发送取消指令，等待任务终止');
      if (state.taskId === id) pollTick();
    }).catch(function (err) {
      handleError(err, '取消任务失败');
      if (err && err.status === 409 && state.taskId === id) pollTick();
    }).then(function () {
      state.cancelPending = false;
      updateSubmitState();
    });
  }

  function openReport(taskId) {
    var id = taskId || state.taskId;
    if (!id) {
      toast('info', '暂无可导出的任务');
      return;
    }
    var popup = window.open(API.tasks + '/' + encodeURIComponent(id) + '/report', '_blank');
    if (!popup) toast('info', '浏览器拦截了新标签页，请允许弹窗后重试');
  }

  function clearResult() {
    stopPolling();
    state.taskId = null;
    state.task = null;
    state.pollInFlight = false;
    state.pollErrorShown = false;
    state.openPages = new Set();
    state.submitPending = false;
    state.cancelPending = false;
    lastLogSignature = '';
    lastCurrentUrl = null;
    showView(state.tasks.length ? 'tasks' : 'empty');
    setStageState(els.emptyStateTag, 'idle', 'IDLE');
    updateSubmitState();
    void loadTasks(true).catch(function () { /* silent */ });
    if (els.domain) els.domain.focus();
  }

  function leaveDetail() {
    stopPolling();
    showView('tasks');
    void loadTasks(true).catch(function () { /* silent */ });
  }

  function cancelTaskById(id, button) {
    if (!id) return;
    if (button) button.disabled = true;
    api(API.tasks + '/' + encodeURIComponent(id), { method: 'DELETE' }).then(function () {
      toast('ok', '已发送取消指令，等待任务终止');
      if (state.taskId === id) pollTick();
      return loadTasks(true).catch(function () { /* silent */ });
    }).catch(function (err) {
      if (button) button.disabled = false;
      handleError(err, '取消任务失败');
    });
  }

  /* ------------------------------------------------------------------- add word */

  function addCustomWord() {
    if (state.addingWord) return Promise.resolve();
    if (!els.customWordInput) return Promise.resolve();
    var raw = String(els.customWordInput.value || '').trim();
    if (!raw) {
      els.customWordInput.focus();
      return Promise.resolve();
    }
    if (/\s/.test(raw)) {
      toast('error', '词条不能包含空格或换行');
      els.customWordInput.focus();
      return Promise.resolve();
    }
    if (Array.from(raw).length > 32) {
      toast('error', '词条最长 32 个字符');
      return Promise.resolve();
    }
    if (state.customWords.some(function (item) { return item && item.word === raw; })) {
      toast('info', '该词已在额外词库中');
      els.customWordInput.value = '';
      return Promise.resolve();
    }

    state.addingWord = true;
    setBusyBtn(els.customWordAdd, true);
    return api(API.customWords, { method: 'POST', body: { word: raw } }).then(function (data) {
      var item = data && typeof data.word === 'string'
        ? data
        : { word: raw, category: 'CUSTOM', addedAt: new Date().toISOString() };
      state.customWords = [item].concat(state.customWords.filter(function (w) { return !w || w.word !== item.word; }));
      state.customLoaded = true;
      renderCustomChips();
      els.customWordInput.value = '';
      toast('ok', '已添加「' + item.word + '」');
    }).catch(function (err) {
      handleError(err, '添加词条失败');
    }).then(function () {
      state.addingWord = false;
      setBusyBtn(els.customWordAdd, false);
      if (els.customWordInput) els.customWordInput.focus();
    });
  }

  function removeCustomWord(word, button) {
    if (!word || !button) return;
    button.disabled = true;
    api(API.customWords + '?word=' + encodeURIComponent(word), { method: 'DELETE' }).then(function () {
      state.customWords = state.customWords.filter(function (item) { return !item || item.word !== word; });
      renderCustomChips();
      toast('ok', '已删除「' + word + '」');
    }).catch(function (err) {
      button.disabled = false;
      handleError(err, '删除词条失败');
    });
  }

  /* ---------------------------------------------------------------------- form */

  function normalizeTarget(raw) {
    var value = String(raw || '').trim();
    if (!value) return { error: '请输入目标域名，例如 example.com' };
    if (/\s/.test(value)) return { error: '目标域名不能包含空格' };
    if (value.length > 500) return { error: '目标域名过长' };
    var schemeMatch = /^(https?):\/\//i.exec(value);
    var scheme = schemeMatch ? schemeMatch[1].toLowerCase() : '';
    value = value.replace(/^[a-z][a-z0-9+.-]*:\/\//i, '');
    value = value.replace(/^\/+/, '');
    value = value.replace(/\/+$/, '');
    if (!value) return { error: '目标域名格式不正确，例如 example.com' };
    var hostPart = value.split(/[/?#]/)[0];
    var host = hostPart.replace(/:\d{1,5}$/, '');
    var hostPattern = /^(?:localhost|(?:\d{1,3}\.){3}\d{1,3}|(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.)+[a-z]{2,63})$/i;
    if (!host || !hostPattern.test(host)) {
      return { error: '目标域名格式不正确，例如 example.com' };
    }
    return { value: (scheme ? scheme + '://' : '') + value };
  }

  function readIntField(input, label, min, max, fallback) {
    var raw = input ? String(input.value || '').trim() : '';
    if (!raw || Number(raw) === 0) {
      if (input) input.value = String(fallback);
      return { value: fallback };
    }
    var n = Number(raw);
    if (!Number.isFinite(n) || !Number.isInteger(n) || n < min || n > max) {
      return { error: label + '需为 ' + min + '–' + max + ' 的整数' };
    }
    return { value: n };
  }

  function buildPayload() {
    var domainResult = normalizeTarget(els.domain ? els.domain.value : '');
    if (domainResult.error) return { error: domainResult.error, focus: els.domain };

    var depthResult = readIntField(els.depth, '抓取深度', 1, 4, state.defaults.depth);
    if (depthResult.error) return { error: depthResult.error, focus: els.depth };

    var pagesResult = readIntField(els.maxPages, '最大页数', 1, 300, state.defaults.maxPages);
    if (pagesResult.error) return { error: pagesResult.error, focus: els.maxPages };

    var concurrencyResult = readIntField(els.concurrency, '抓取并发', 1, 16, state.defaults.concurrency);
    if (concurrencyResult.error) return { error: concurrencyResult.error, focus: els.concurrency };

    var selected = state.categories.map(function (cat) { return cat.category; }).filter(function (key) {
      return state.selectedCats.has(key);
    });
    if (state.categories.length > 0 && selected.length === 0) {
      return { error: '请至少勾选一个词库分类', focus: null };
    }

    var customWords = state.customWords.map(function (item) {
      return item && typeof item.word === 'string' ? item.word.trim() : '';
    }).filter(function (word) {
      return !!word;
    });

    return {
      payload: {
        domain: domainResult.value,
        categories: selected,
        customWords: customWords,
        depth: depthResult.value,
        maxPages: pagesResult.value,
        concurrency: concurrencyResult.value,
        useLlmReview: !!(els.swLlm && els.swLlm.checked),
        useVision: !!(els.swVision && els.swVision.checked),
        respectRobots: !!(els.swRobots && els.swRobots.checked)
      }
    };
  }

  function onSubmit(event) {
    if (event) event.preventDefault();
    if (state.submitPending) return Promise.resolve();

    var built = buildPayload();
    if (built.error) {
      toast('error', built.error);
      if (built.focus && typeof built.focus.focus === 'function') built.focus.focus();
      return Promise.resolve();
    }

    state.submitPending = true;
    updateSubmitState();

    return api(API.tasks, { method: 'POST', body: built.payload }).then(function (data) {
      var taskId = data && typeof data.taskId === 'string' ? data.taskId : '';
      if (!taskId) throw makeApiError('后端未返回 taskId', 'missing taskId', 200, false);
      state.taskId = taskId;
      state.task = null;
      state.openPages = new Set();
      state.tasks = [{
        taskId: taskId,
        domain: built.payload.domain,
        status: 'RUNNING',
        riskLevel: 'NONE',
        phase: 'RESOLVING',
        percent: 8,
        hitPages: 0,
        hitCount: 0,
        crawledPages: 0,
        startedAt: new Date().toISOString()
      }].concat(state.tasks);
      showView('tasks');
      renderTasks();
      renderQueueMeta();
      toast('ok', '任务已创建，正在任务列表中运行 · ' + shortId(taskId));
      return loadTasks(true).catch(function () { /* silent */ });
    }).catch(function (err) {
      handleError(err, '创建巡检任务失败');
    }).then(function () {
      state.submitPending = false;
      updateSubmitState();
    });
  }

  /* --------------------------------------------------------------------- loaders */

  function loadSystem() {
    return api(API.system).then(function (data) {
      state.system = data && typeof data === 'object' ? data : {};
      state.systemLoaded = true;
      renderSystem();
    });
  }

  function loadCategories() {
    return api(API.categories).then(function (data) {
      var list = data && Array.isArray(data.categories) ? data.categories : [];
      state.categories = list.map(function (cat) {
        if (!cat || typeof cat !== 'object' || typeof cat.category !== 'string') return null;
        return {
          category: cat.category,
          name: typeof cat.name === 'string' ? cat.name : '',
          riskLevel: normalizeRisk(cat.riskLevel, categoryRisk(cat.category)),
          words: Array.isArray(cat.words) ? cat.words : []
        };
      }).filter(Boolean);
      mergeCategorySelection(state.categories);
      renderCategories();
    });
  }

  function loadCustomWords() {
    return api(API.customWords).then(function (data) {
      var list = data && Array.isArray(data.words) ? data.words : [];
      state.customWords = list.filter(function (item) {
        return item && typeof item.word === 'string' && item.word;
      });
      state.customLoaded = true;
      renderCustomChips();
    });
  }

  function stopQueuePolling() {
    if (state.tasksTimer !== null) {
      window.clearTimeout(state.tasksTimer);
      state.tasksTimer = null;
    }
  }

  function scheduleQueuePolling() {
    stopQueuePolling();
    if (!queueHasRunning() || document.hidden) return;
    state.tasksTimer = window.setTimeout(function () {
      if (state.tasksBusy) { scheduleQueuePolling(); return; }
      loadTasks(true).catch(function () { /* silent */ });
    }, QUEUE_POLL_MS);
  }

  function loadTasks(silent) {
    if (state.tasksBusy) return Promise.resolve();
    state.tasksBusy = true;
    if (els.queueRefresh) {
      els.queueRefresh.disabled = true;
      els.queueRefresh.classList.add('is-spinning');
    }
    return api(API.tasks).then(function (data) {
      var list = data && Array.isArray(data.tasks) ? data.tasks : [];
      state.tasks = list.filter(function (task) {
        return task && typeof task === 'object' && task.taskId;
      }).slice(0, 20);
      state.tasksLoaded = true;
      renderTasks();
      renderQueueMeta();
      scheduleQueuePolling();
    }).catch(function (err) {
      scheduleQueuePolling();
      if (silent) throw err;
      handleError(err, '读取任务列表失败');
    }).finally(function () {
      state.tasksBusy = false;
      if (els.queueRefresh) {
        els.queueRefresh.disabled = false;
        els.queueRefresh.classList.remove('is-spinning');
      }
    });
  }

    function renderBootFallbacks() {
    if (els.statusStrip) els.statusStrip.classList.remove('is-loading');
    if (!state.systemLoaded) setText(els.libMeta, '后端未连接 · 系统状态未知');
    if (!state.catsLoaded) {
      clearNode(els.categoryList);
      els.categoryList.appendChild(el('div', 'skeleton', '词库加载失败，请点击顶部「重试连接」'));
      els.categoryList.setAttribute('aria-busy', 'false');
      if (els.catSelectAll) els.catSelectAll.disabled = true;
      if (els.catSelectNone) els.catSelectNone.disabled = true;
    }
    if (!state.customLoaded) {
      clearNode(els.customChips);
      els.customChips.appendChild(el('span', 'chips-empty', '额外词库加载失败'));
    }
    if (!state.tasksLoaded) {
      clearNode(els.taskList);
      els.taskList.appendChild(el('div', 'skeleton', '任务列表加载失败，点击刷新重试'));
      els.taskList.setAttribute('aria-busy', 'false');
    }
  }

  function boot() {
    if (state.booting) return Promise.resolve();
    state.booting = true;
    if (els.statusStrip) els.statusStrip.classList.add('is-loading');

    return Promise.allSettled([
      loadSystem(),
      loadCategories(),
      loadCustomWords(),
      loadTasks(true)
    ]).then(function (results) {
      var errors = results.filter(function (r) { return r.status === 'rejected'; }).map(function (r) { return r.reason; });
      var offlineCount = errors.filter(function (err) { return err && err.offline; }).length;

      if (errors.length && offlineCount === errors.length) {
        markOffline();
      } else {
        if (offlineCount > 0) markOffline();
        var other = errors.filter(function (err) { return !(err && err.offline); })[0];
        if (other) handleError(other, '初始化数据加载失败');
        if (!errors.length) markOnline();
      }
      renderBootFallbacks();
    }).then(function () {
      state.booting = false;
      if (state.tasks.length && state.view === 'empty') showView('tasks');
    });
  }

  function retryConnection() {
    if (state.retrying) return;
    state.retrying = true;
    if (els.retryBtn) setBusyBtn(els.retryBtn, true);
    setText(els.retryLabel, '重试中');

    boot().then(function () {
      if (state.offline) {
        toast('error', '仍无法连接后端服务，请确认是否已启动');
      } else {
        toast('ok', '已重新连接后端服务');
      }
    }).catch(function (err) {
      handleError(err, '重试连接失败');
    }).then(function () {
      state.retrying = false;
      setBusyBtn(els.retryBtn, false);
      setText(els.retryLabel, '重试连接');
    });
  }

  /* ------------------------------------------------------------------- bindings */

  function bindEvents() {
    if (els.scanForm) {
      els.scanForm.addEventListener('submit', function (event) {
        event.preventDefault();
        void onSubmit();
      });
    }

    if (els.sampleFill) {
      els.sampleFill.addEventListener('click', function () {
        if (!els.domain) return;
        els.domain.value = 'https://example.com';
        els.domain.focus();
        if (typeof els.domain.select === 'function') els.domain.select();
      });
    }

    if (els.catSelectAll) {
      els.catSelectAll.addEventListener('click', function () { selectAllCategories(true); });
    }
    if (els.catSelectNone) {
      els.catSelectNone.addEventListener('click', function () { selectAllCategories(false); });
    }
    if (els.categoryList) {
      els.categoryList.addEventListener('change', function (event) {
        var cb = event.target && event.target.closest ? event.target.closest('input[data-category]') : null;
        if (!cb) return;
        var key = cb.getAttribute('data-category');
        if (!key) return;
        if (cb.checked) state.selectedCats.add(key);
        else state.selectedCats.delete(key);
        syncCategoriesUI();
      });
      els.categoryList.addEventListener('click', function (event) {
        var main = event.target && event.target.closest ? event.target.closest('.cat-main') : null;
        if (!main) return;
        var card = main.closest('.cat');
        if (!card) return;
        var open = card.classList.toggle('is-open');
        main.setAttribute('aria-expanded', open ? 'true' : 'false');
      });
    }

    if (els.customWordAdd) {
      els.customWordAdd.addEventListener('click', function () { void addCustomWord(); });
    }
    if (els.customWordInput) {
      els.customWordInput.addEventListener('keydown', function (event) {
        if (event.key === 'Enter') {
          event.preventDefault();
          void addCustomWord();
        }
      });
    }
    if (els.customChips) {
      els.customChips.addEventListener('click', function (event) {
        var button = event.target && event.target.closest ? event.target.closest('.chip-x') : null;
        if (!button) return;
        removeCustomWord(button.getAttribute('data-word'), button);
      });
    }

    if (els.queueRefresh) {
      els.queueRefresh.addEventListener('click', function () {
        loadTasks(false).catch(function (err) { handleError(err, '读取任务列表失败'); });
      });
    }
    if (els.taskList) {
      els.taskList.addEventListener('click', function (event) {
        var button = event.target && event.target.closest ? event.target.closest('[data-task-action]') : null;
        if (button) {
          var action = button.getAttribute('data-task-action');
          var actionId = button.getAttribute('data-task-id');
          if (!actionId) return;
          event.preventDefault();
          if (action === 'view') void openTask(actionId, '');
          else if (action === 'cancel') cancelTaskById(actionId, button);
          else if (action === 'report') openReport(actionId);
          return;
        }
        var item = event.target && event.target.closest ? event.target.closest('.task-item') : null;
        if (!item) return;
        var taskId = item.getAttribute('data-task-id');
        if (!taskId) return;
        void openTask(taskId, '');
      });
    }
    if (els.runBack) els.runBack.addEventListener('click', function () { leaveDetail(); });
    if (els.resultBack) els.resultBack.addEventListener('click', function () { leaveDetail(); });

        if (els.cancelBtn) els.cancelBtn.addEventListener('click', function () { cancelTask(); });
    if (els.runExportBtn) els.runExportBtn.addEventListener('click', function () { openReport(); });
    if (els.exportBtn) els.exportBtn.addEventListener('click', function () { openReport(); });
    if (els.clearBtn) els.clearBtn.addEventListener('click', function () { clearResult(); });
    if (els.retryBtn) els.retryBtn.addEventListener('click', function () { retryConnection(); });

    if (els.pagesList) {
      els.pagesList.addEventListener('click', function (event) {
        var head = event.target && event.target.closest ? event.target.closest('.page-head') : null;
        if (!head) return;
        var card = head.closest('.page-card');
        if (!card) return;
        var pageId = card.getAttribute('data-page-id') || '';
        if (!pageId) return;
        var willOpen = !card.classList.contains('is-open');
        card.classList.toggle('is-open', willOpen);
        head.setAttribute('aria-expanded', willOpen ? 'true' : 'false');
        if (willOpen) state.openPages.add(pageId);
        else state.openPages.delete(pageId);
      });
    }

    document.addEventListener('visibilitychange', function () {
      if (document.hidden) {
        stopQueuePolling();
        return;
      }
      if (queueHasRunning()) void loadTasks(true).catch(function () { /* silent */ });
      if (!state.taskId) return;
      if (!state.task || !isTerminal(normalizeStatus(state.task.status))) pollTick();
    });
  }

  function init() {
    if (els.runExportBtn) {
      els.runExportBtn.disabled = true;
      els.runExportBtn.title = '巡检结束后可导出 JSON';
    }
    showView(state.tasks.length ? 'tasks' : 'empty');
    updateSubmitState();
    renderCustomChips();
    bindEvents();
    void boot();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
