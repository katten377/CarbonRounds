globalThis.CarbonRoundsIcons ||= (() => {
  const ns = 'http://www.w3.org/2000/svg';
  const strokes = {
    bell: 'M4.6 14.5h10.8c-1.1-.9-1.6-2-1.6-4.1V8.6a3.8 3.8 0 0 0-7.6 0v1.8c0 2.1-.5 3.2-1.6 4.1ZM8.1 16.3a2 2 0 0 0 3.8 0M10 3v1.7',
    list: 'M7 5h10M7 10h10M7 15h10M3 5h.2M3 10h.2M3 15h.2',
    grid: 'M3 3h5v5H3zM12 3h5v5h-5zM3 12h5v5H3zM12 12h5v5h-5z',
    search: 'M13.6 13.6 17 17m-2.1-7.7a5.6 5.6 0 1 1-11.2 0 5.6 5.6 0 0 1 11.2 0Z',
    send: 'm3 9 14-6-4.5 14-3-6.5L3 9Zm6.5 1.5L17 3',
    star: 'm10 2.2 2.3 4.9 5.4.7-3.9 3.8.9 5.4-4.7-2.6-4.7 2.6.9-5.4-3.9-3.8 5.4-.7L10 2.2Z',
    check: 'm4 10 4 4 8-8',
    difficulty: 'm11 2.5-6 8H9L8 17.5l7-9h-4l1-6Z',
    user: 'M13 6.5a3 3 0 1 1-6 0 3 3 0 0 1 6 0ZM4 16v-1a4 4 0 0 1 4-4h4a4 4 0 0 1 4 4v1',
    users:
      'M11 6.5a2.8 2.8 0 1 1-5.6 0 2.8 2.8 0 0 1 5.6 0ZM3 16v-1a3.5 3.5 0 0 1 3.5-3.5H10a3.5 3.5 0 0 1 3.5 3.5v1M13 4a2.6 2.6 0 0 1 0 5m2 2.5a3 3 0 0 1 2.5 3V16',
    bookmark: 'M5 3h10v14l-5-3-5 3V3Z',
    calendar: 'M3 5h14v12H3zM3 9h14M7 3v4m6-4v4M7 12h1m4 0h1',
    lock: 'M5 9h10v7H5zM7 9V6a3 3 0 0 1 6 0v3',
    eye: 'M2.5 10s2.7-5 7.5-5 7.5 5 7.5 5-2.7 5-7.5 5-7.5-5-7.5-5Zm10 0a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z',
    rating: 'M4 16v-3m4 3v-6m4 6V7m4 9V4',
    arrowUp: 'm5 10 5-5 5 5m-5-5v11',
    down: 'm4.5 7.5 5.5 5.5 5.5-5.5',
    chevronUp: 'm4.5 12.5 5.5-5.5 5.5 5.5',
    chevronLeft: 'm12.5 4.5-5.5 5.5 5.5 5.5',
    chevronRight: 'm7.5 4.5 5.5 5.5-5.5 5.5',
    folderOpen: 'M2.5 15.5v-11h5l2 2H17v2.5M2.5 15.5 6 9h12l-3.5 6.5h-12Z',
    folder: 'M2.5 4.5h5l2 2H17v9H2.5z',
    warning: 'M10 3 18 17H2L10 3ZM10 8v4m0 2.5h.1',
    sort: 'm6.5 7 3.5-3.5L13.5 7m-7 6 3.5 3.5 3.5-3.5',
    close: 'm5 5 10 10M15 5 5 15',
    mail: 'M3 5h14v10H3zM3 6l7 5 7-5',
    gear: 'M8 3h4l.5 2.2 1.4.8 2-.7 2 3.4-1.6 1.5v1.6l1.6 1.5-2 3.4-2-.7-1.4.8L12 19H8l-.5-2.2-1.4-.8-2 .7-2-3.4 1.6-1.5v-1.6L2.1 8.7l2-3.4 2 .7 1.4-.8L8 3Zm4.5 8a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z',
    contribution:
      'm10 2.2 2.3 4.9 5.4.7-3.9 3.8.9 5.4-4.7-2.6-4.7 2.6.9-5.4-3.9-3.8 5.4-.7L10 2.2Z',
    comment: 'M4 4h12v9H9l-5 4V4Z',
    clock: 'M10 3a7 7 0 1 1 0 14 7 7 0 0 1 0-14Zm0 3.5v4l2.5 1.5',
    refresh: 'M15.5 7A6.2 6.2 0 1 0 16 12m0-8v4h-4',
    note: 'M5 3h6l4 4v10H5zM11 3v4h4M7.5 10h5m-5 3h5',
    edit: 'm4 13 9-9 3 3-9 9-4 1 1-4Zm7.5-7.5 3 3',
    info: 'M10 3a7 7 0 1 1 0 14 7 7 0 0 1 0-14Zm0 6v4m0-6.5h.1',
    question: 'M10 3a7 7 0 1 1 0 14 7 7 0 0 1 0-14Zm-2.1 5.2a2.1 2.1 0 1 1 3.4 1.65c-.9.7-1.3 1.05-1.3 2.15M10 14h.1',
    collapse: 'M3.5 3.5h13v13h-13zM7 10h6',
    expand: 'M3.5 3.5h13v13h-13zM7 10h6M10 7v6',
    tag: 'M3 3h7l7 7-7 7-7-7V3Zm4 4h.1',
    paperclip: 'm7 11 5.5-5.5a2.1 2.1 0 0 1 3 3L8 16a3.5 3.5 0 0 1-5-5l7.5-7.5',
  };
  // The site swaps exact source files on hover and after a vote. Keep
  // neutral/active separate so a generic link hover cannot imitate a vote.
  const voteKinds = {
    'comment-voteup-blue.png': ['comment-vote-up', 'up', 'comment'],
    'comment-votedown-blue.png': ['comment-vote-down', 'down', 'comment'],
    'comment-voteup.png': ['comment-vote-up-on', 'up', 'comment'],
    'comment-votedown.png': ['comment-vote-down-on', 'down', 'comment'],
    'voteup-gray.png': ['topic-vote-up', 'up', 'topic'],
    'votedown-gray.png': ['topic-vote-down', 'down', 'topic'],
    'voteup-voted.png': ['topic-vote-up-on', 'up', 'topic'],
    'votedown-voted.png': ['topic-vote-down-on', 'down', 'topic'],
  };
  const voteShapes = Object.fromEntries(Object.values(voteKinds).map(([kind, direction]) => [
    kind, direction === 'up' ? 'M10 3.5 18 15.5H2Z' : 'M2 4.5h16L10 16.5Z',
  ]));
  const assets = {
    'submit-22x22.png': 'send',
    'lightning-16x16.png': 'difficulty',
    'ok-16x16.png': 'check',
    'magnifier-medium.png': 'search',
    'search-16x16.png': 'search',
    'control-270.png': 'down',
    'tablesorter-bg.gif': 'sort',
    'tablesorter-asc.gif': 'arrowUp',
    'tablesorter-desc.gif': 'down',
    'close-10x10.png': 'close',
    'rating-24x24.png': 'rating',
    'rating-16x16.png': 'rating',
    'star_blue_16.png': 'contribution',
    'star_blue_24.png': 'contribution',
    'star_yellow_24.png': 'users',
    'mail_generic.png': 'mail',
    'blog.png': 'note',
    'hourglass.png': 'clock',
    'new-comment.png': 'comment',
    'comment-12x12.png': 'comment',
    'x-update-12x12.png': 'refresh',
    'refresh.png': 'refresh',
    'update.png': 'refresh',
    'settings.png': 'gear',
    'gear.png': 'gear',
    'cog.png': 'gear',
    'settings-24x24.png': 'gear',
    'mail.png': 'mail',
    'email.png': 'mail',
    'mail-24x24.png': 'mail',
    'mail_generic_24.png': 'mail',
  };
  const fontIcons = {
    'icon-list': 'list',
    'icon-th-list': 'list',
    'fa-list': 'list',
    'la-list': 'list',
    'la-list-ul': 'list',
    'fa-list-ul': 'list',
    'icon-th': 'grid',
    'icon-th-large': 'grid',
    'fa-th-large': 'grid',
    'icon-search': 'search',
    'fa-search': 'search',
    'la-search': 'search',
    'icon-circle-arrow-up': 'arrowUp',
    'icon-chevron-down': 'down',
    'icon-chevron-up': 'arrowUp',
    'la-angle-down': 'down',
    'la-angle-up': 'chevronUp',
    'la-angle-left': 'chevronLeft',
    'la-angle-right': 'chevronRight',
    'icon-folder-open-alt': 'folderOpen',
    'icon-folder-close-alt': 'folder',
    'icon-folder-open': 'folderOpen',
    'icon-folder-close': 'folder',
    'icon-file-text-alt': 'note',
    'icon-warning-sign': 'warning',
    'icon-ok': 'check',
    'icon-time': 'clock',
    'icon-comment': 'comment',
    'icon-comments': 'comment',
    'icon-envelope': 'mail',
    'icon-edit': 'edit',
    'icon-pencil': 'edit',
    'icon-info-sign': 'info',
    'icon-question-sign': 'question',
    'icon-collapse': 'collapse',
    'icon-expand': 'expand',
    'icon-remove': 'close',
    'icon-refresh': 'refresh',
    'icon-bookmark': 'bookmark',
    'icon-bookmark-empty': 'bookmark',
    'icon-calendar': 'calendar',
    'icon-lock': 'lock',
    'icon-eye-open': 'eye',
    'icon-cog': 'gear',
    'icon-wrench': 'gear',
    'fa-cog': 'gear',
    'fa-gear': 'gear',
    'icon-envelope-alt': 'mail',
    'fa-envelope': 'mail',
    'icon-star': 'star-on',
    'icon-star-empty': 'star',
    'fa-star': 'star-on',
    'fa-star-o': 'star',
  };
  function make(kind, cls) {
    const svg = document.createElementNS(ns, 'svg'),
      path = document.createElementNS(ns, 'path');
    svg.setAttribute('class', cls);
    svg.setAttribute('viewBox', '0 0 20 20');
    svg.setAttribute('aria-hidden', 'true');
    svg.setAttribute('focusable', 'false');
    const isVote = Object.hasOwn(voteShapes, kind);
    path.setAttribute('d', isVote ? voteShapes[kind] : strokes[kind] || strokes.star);
    path.setAttribute('fill', isVote || kind === 'star-on' || kind === 'contest-level-star' ? 'currentColor' : 'none');
    path.setAttribute('stroke', isVote ? 'none' : 'currentColor');
    path.setAttribute('stroke-width', '1.5');
    path.setAttribute('stroke-linecap', 'round');
    path.setAttribute('stroke-linejoin', 'round');
    svg.append(path);
    return svg;
  }
  function type(el) {
    if (el.closest('.header-bell,.header-bell__img,.fx-bell-native,.fx-bell-surface,.fx-native-logo,.cr-brand')) return null;
    if (el.closest('.ttypography,.problem-statement')) return null;
    if (el.tagName === 'I')
      return [...el.classList]
        .map((c) => (Object.hasOwn(fontIcons, c) ? fontIcons[c] : null))
        .find(Boolean);
    if (el.tagName !== 'IMG') return null;
    const source = el.getAttribute('src') || '';
    let url;
    try {
      url = new URL(source, location.href);
    } catch {
      return null;
    }
    if (
      !['codeforces.com', 'www.codeforces.com', 'codeforces.org', 'sta.codeforces.com'].includes(
        url.hostname
      )
    )
      return null;
    const clean = url.pathname.toLowerCase();
    if (!clean.includes('/images/')) return null;
    const filename = clean.split('/').pop();
    if (Object.hasOwn(voteKinds, filename)) {
      if (!clean.includes('/images/actions/')) return null;
      const [kind, direction, context] = voteKinds[filename];
      const link = el.closest('a');
      if (!link || link !== el.parentElement) return null;
      if (context === 'comment') {
        return link.classList.contains('vote-for-comment') &&
          link.getAttribute('votedirection') === (direction === 'up' ? '1' : '-1') &&
          link.closest('table.comment-table .CommentVoteFrame') ? kind : null;
      }
      return [...link.classList].some(c => new RegExp('^topic-vote-' + direction + '-[0-9]+$').test(c)) &&
        link.closest('.topic .meta .left-meta') ? kind : null;
    }
    // Confirmed native metadata only. Never cover language flags or an
    // illustration/inline icon in author-provided prose.
    if (clean.includes('/images/blog/')) {
      if (filename === 'tags.png' && el.closest('.topic')) return 'tag';
      if (el.closest('.topic .meta .right-meta')) {
        if (filename === 'user_16x16.png') return 'user';
        if (filename === 'date_16x16.png') return 'calendar';
        if (filename === 'comments_16x16.png') return 'comment';
      }
    }
    if (clean.includes('/images/icons/')) {
      if (filename === 'paperclip-16x16.png' && el.closest('.topic')) return 'paperclip';
      if (filename === 'team.png' && el.closest('.datatable td.left')) return 'users';
      if (filename === 'comments-48x48.png' && el.closest('.comments .title')) return 'comment';
    }
    if (el.closest('img.friendStar') && /^star[-_](?:gray|grey|yellow|gold)[-_]24\.png$/.test(filename)) {
      if (el.closest('img.removeFriend')) return 'star-on';
      if (el.closest('img.addFriend')) return 'star';
      return /(?:yellow|gold)/.test(filename) ? 'star-on' : 'star';
    }
    if (el.closest('.user-info,.info')) {
      const href = el.closest('a')?.getAttribute('href') || '';
      if (
        /^(?:settings|gear|cog|wrench|preferences)(?:[-_].*)?\.(?:png|gif|svg)$/.test(filename) ||
        /^\/settings(?:\/|\?|$)/.test(href)
      )
        return 'gear';
      if (
        /^(?:mail|email|envelope)(?:[-_].*)?\.(?:png|gif|svg)$/.test(filename) ||
        /^mailto:/i.test(href)
      )
        return 'mail';
      if (/^star[-_]blue(?:[-_].*)?\.(?:png|gif|svg)$/.test(filename)) return 'contribution';
    }
    // Native gym and group contest difficulty markers are not favorite toggles.
    if (filename === 'star_yellow_16.png') {
      const path = new URL(location.href).pathname;
      if (/^\/(?:gyms?|group\/[^/]+\/contests)(?:\/page\/\d+)?\/?$/.test(path) &&
          el.closest('.datatable td.right > div[title] > img')) return 'contest-level-star';
    }
    if (filename === 'user.png') return el.closest('.datatable') ? 'user' : null;
    const fav = el.closest('[class*="favorite"],[class*="favourite"],[data-favorite],.act');
    if (fav && /^(?:star|fav)/.test(filename)) {
      const tokens = filename.replace(/\.[^.]+$/, '').split(/[-_]/);
      return !tokens.some((t) => ['inactive', 'unselected', 'disabled', 'off'].includes(t)) &&
        tokens.some((t) => ['yellow', 'gold', 'active', 'selected', 'enabled', 'on'].includes(t))
        ? 'star-on'
        : 'star';
    }
    return Object.hasOwn(assets, filename) ? assets[filename] : null;
  }
  function watch(shell, nav) {
    const records = new Map(),
      queue = new Set(), owned = new WeakSet();
    const search = nav?.querySelector('form[action*="/search"]');
    const loupe = search?.querySelector('input.search,input[type=search]')
      ? make('search', 'fx-search-svg')
      : null;
    if (loupe) {
      owned.add(loupe);
      search.classList.add('fx-search-form');
      search.append(loupe);
    }
    let frame = 0,
      allGeometry = true;
    const scrollScopes = new Set();
    function requestDraw() {
      if (!frame) frame = requestAnimationFrame(draw);
    }
    function schedule() {
      allGeometry = true;
      requestDraw();
    }
    function scrolled(event) {
      if (event.target?.nodeType !== 1 ||
          ![...records.values()].some(saved => saved.clipScopes.includes(event.target))) return;
      // Only a scrollport between the native and absolute containing block
      // can move/clip the native independently. Other scrolling is free.
      scrollScopes.add(event.target);
      requestDraw();
    }
    const resize = typeof ResizeObserver === 'function' ? new ResizeObserver(schedule) : null;
    resize?.observe(shell);
    function drop(el, saved) {
      resize?.unobserve(el);
      el.classList.remove('fx-ui-native');
      saved.svg.remove();
      owned.delete(saved.svg);
      records.delete(el);
    }
    function sync(el) {
      const current = records.get(el),
        kind = el.isConnected && shell.contains(el) ? type(el) : null;
      if (current && current.kind !== kind) drop(el, current);
      if (!kind) {
        // Codeforces may clone an already decorated element before changing
        // its source. A clone with no recognized icon must stay native.
        if (el.classList.contains('fx-ui-native')) el.classList.remove('fx-ui-native');
        return;
      }
      let saved = records.get(el);
      if (!saved) {
        const svg = make(kind, 'fx-ui-svg');
        owned.add(svg);
        svg.dataset.fxIcon = kind;
        // The native element keeps its exact slot, title, focus and handlers.
        // The decoration is out of flow and never receives pointer events.
        svg.setAttribute('data-fx-icon-hidden', '');
        el.classList.add('fx-ui-native');
        el.after(svg);
        saved = { svg, kind, width: 0, height: 0, x: 0, y: 0, clip: '', clipScopes: [] };
        records.set(el, saved);
        resize?.observe(el);
      }
      if (saved.svg.parentElement !== el.parentElement || el.nextElementSibling !== saved.svg)
        el.after(saved.svg);
    }
    const px = (value) => Math.round(value * 1000) / 1000 + 'px';
    const moved = (a, b) => Math.abs(a - b) > 0.02;
    function size(saved, width, height) {
      if (moved(saved.width, width)) {
        saved.width = width;
        saved.svg.style.width = px(width);
      }
      if (moved(saved.height, height)) {
        saved.height = height;
        saved.svg.style.height = px(height);
      }
    }
    function ancestorInfo(node, cache) {
      if (cache.has(node)) return cache.get(node);
      const css = getComputedStyle(node),
        nonNone = name => !!css[name] && css[name] !== 'none',
        block = (!!css.position && css.position !== 'static') ||
          ['transform', 'translate', 'rotate', 'scale', 'perspective', 'filter', 'backdropFilter'].some(nonNone) ||
          /(?:layout|paint|strict|content)/.test(css.contain || '') ||
          (!!css.containerType && css.containerType !== 'normal') || css.contentVisibility === 'auto' ||
          /(?:transform|perspective|filter|contain)/.test(css.willChange || ''),
        clips = value => ['auto', 'scroll', 'hidden', 'clip', 'overlay'].includes(value),
        x = clips(css.overflowX), y = clips(css.overflowY);
      const info = { block, x, y };
      if (!block && (x || y)) {
        const box = node.getBoundingClientRect(),
          sx = box.width / node.offsetWidth || 1, sy = box.height / node.offsetHeight || 1;
        info.left = box.left + node.clientLeft * sx;
        info.top = box.top + node.clientTop * sy;
        info.right = info.left + node.clientWidth * sx;
        info.bottom = info.top + node.clientHeight * sy;
      }
      cache.set(node, info);
      return info;
    }
    function clipFor(el, saved, r, sx, sy, cache) {
      // An absolute element can escape an overflow ancestor when its containing
      // block is outside that ancestor. Mirror only those native clip edges;
      // clipping at/above the containing block is already handled by CSS.
      let left = r.left, right = r.left + r.width, top = r.top, bottom = r.top + r.height;
      const scopes = [];
      for (let node = el.parentElement; node; node = node.parentElement) {
        const info = ancestorInfo(node, cache);
        if (info.block) break;
        if (!(info.x || info.y)) continue;
        scopes.push(node);
        if (info.x) { left = Math.max(left, info.left); right = Math.min(right, info.right); }
        if (info.y) { top = Math.max(top, info.top); bottom = Math.min(bottom, info.bottom); }
      }
      saved.clipScopes = scopes;
      if (right <= left || bottom <= top) return 'inset(50%)';
      const cuts = [(top-r.top)/sy, (r.left+r.width-right)/sx,
        (r.top+r.height-bottom)/sy, (left-r.left)/sx];
      return cuts.some(c => c > 0.02) ? `inset(${cuts.map(px).join(' ')})` : '';
    }
    function align(targets) {
      // Batch geometric reads before writes. An absolutely positioned sibling
      // contributes no flex/grid/inline width or height; its static anchor is
      // corrected against the native box even with margins, RTL or wrapping.
      const geometries = [];
      for (const [el, saved] of targets) {
        const css = getComputedStyle(el),
          r = el.getBoundingClientRect();
        const hidden =
          css.display === 'none' || css.visibility === 'hidden' || css.visibility === 'collapse' ||
          el.hidden || !Number.isFinite(r.width + r.height) || r.width <= 0 || r.height <= 0;
        geometries.push({ el, saved, r, hidden });
      }
      for (const { saved, r, hidden } of geometries) {
        if (saved.svg.hasAttribute('data-fx-icon-hidden') !== hidden)
          saved.svg.toggleAttribute('data-fx-icon-hidden', hidden);
        if (!hidden && !saved.width) size(saved, r.width, r.height);
      }
      const visible = geometries.filter(({ hidden }) => !hidden);
      // Account for a scaled ancestor, using the decoration's actual CSS-box
      // scale rather than assuming viewport and local CSS coordinates coincide.
      const ancestors = new Map();
      const scales = visible.map(({ el, saved, r }) => {
        const box = saved.svg.getBoundingClientRect();
        const sx = box.width / saved.width || 1, sy = box.height / saved.height || 1;
        return { saved, r, sx, sy, clip: clipFor(el, saved, r, sx, sy, ancestors) };
      });
      for (const { saved, r, sx, sy, clip } of scales) {
        size(saved, r.width / sx, r.height / sy);
        if (saved.clip !== clip) {
          saved.clip = clip;
          saved.svg.style.clipPath = clip;
        }
      }
      const positions = scales.map(({ saved, r, sx, sy }) => {
        const box = saved.svg.getBoundingClientRect();
        return { saved, x: saved.x + (r.left - box.left) / sx, y: saved.y + (r.top - box.top) / sy };
      });
      for (const { saved, x, y } of positions) {
        if (!Number.isFinite(x + y) || (!moved(saved.x, x) && !moved(saved.y, y))) continue;
        saved.x = x;
        saved.y = y;
        saved.svg.style.transform = `translate(${px(x)}, ${px(y)})`;
      }
    }
    function collect(node) {
      if (node.nodeType !== 1) return;
      const decorations = '.fx-ui-svg,.fx-search-svg';
      if (node.matches(decorations) && !owned.has(node)) { node.remove(); return; }
      for (const copy of node.querySelectorAll(decorations)) if (!owned.has(copy)) copy.remove();
      if (node.matches('img,i')) queue.add(node);
      for (const child of node.querySelectorAll('img,i')) queue.add(child);
    }
    function draw() {
      frame = 0;
      for (const [el, item] of records) {
        if (!el.isConnected || !shell.contains(el)) drop(el, item);
        else if (el.nextElementSibling !== item.svg) queue.add(el);
      }
      const changed = queue.size > 0;
      for (const target of queue) sync(target);
      queue.clear();
      const targets = allGeometry || changed ? records : [...records].filter(([el, saved]) =>
        [...scrollScopes].some(scope => saved.clipScopes.includes(scope))
      );
      allGeometry = false;
      scrollScopes.clear();
      align(targets);
    }
    collect(shell);
    draw();
    const updates = new MutationObserver((changes) => {
      let changed = false;
      for (const m of changes) {
        // Geometry writes only affect our own decorative SVGs.
        if (m.target.nodeType === 1 && m.target.closest('.fx-ui-svg,.fx-search-svg')) continue;
        changed = true;
        if (m.type === 'attributes') {
          collect(m.target);
        } else for (const item of m.addedNodes) collect(item);
      }
      if (changed) schedule();
    });
    updates.observe(shell, {
      subtree: true,
      childList: true,
      attributes: true,
      attributeFilter: ['src', 'class', 'style', 'hidden', 'href', 'data-favorite', 'dir', 'width', 'height'],
    });
    globalThis.addEventListener?.('resize', schedule);
    shell.addEventListener?.('scroll', scrolled, { capture: true, passive: true });
    shell.addEventListener?.('load', schedule, true);
    return {
      clear() {
        updates.disconnect();
        resize?.disconnect();
        globalThis.removeEventListener?.('resize', schedule);
        shell.removeEventListener?.('scroll', scrolled, true);
        shell.removeEventListener?.('load', schedule, true);
        cancelAnimationFrame(frame);
        for (const [el, item] of records) drop(el, item);
        queue.clear();
        scrollScopes.clear();
        loupe?.remove();
        if (loupe) search.classList.remove('fx-search-form');
        // A clone can arrive just before disable, before MutationObserver delivery.
        for (const node of shell.querySelectorAll('.fx-ui-svg,.fx-search-svg')) node.remove();
        for (const node of shell.querySelectorAll('.fx-ui-native,.fx-search-form')) {
          node.classList.remove('fx-ui-native');
          node.classList.remove('fx-search-form');
        }
      },
    };
  }
  return Object.freeze({ make, watch });
})();
