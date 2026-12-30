// Derived from the tested CarbonCode progress fallback. The page never fetches
// API data or calls native code. Native Portal explicitly probes and applies
// bounded public results to this exact main document.
((action, token, href, linked, argument) => {
  if (location.origin !== 'https://codeforces.com' || location.href !== href || window.top !== window ||
      typeof token !== 'string' || typeof linked !== 'string') return null;
  const key = '__carbonRoundsSubmissionProgress';
  function create() {
  const S = (() => {
    const origins = new Set(['https://codeforces.com']);
    const handle = value => typeof value === 'string' && /^[A-Za-z0-9._-]{1,24}$/.test(value) ? value.toLowerCase() : '';
    const number = value => typeof value === 'number' && Number.isSafeInteger(value) && value > 0 ? value : null;
    const id = value => typeof value === 'string' && /^[1-9]\d{0,15}$/.test(value) && String(Number(value)) === value ? number(Number(value)) : null;
    const problemIndex = value => typeof value === 'string' && /^[A-Za-z0-9]{1,8}$/.test(value) ? value : '';
    const finalVerdicts = new Set(['OK', 'FAILED', 'COMPILATION_ERROR', 'RUNTIME_ERROR', 'WRONG_ANSWER', 'PRESENTATION_ERROR', 'TIME_LIMIT_EXCEEDED', 'MEMORY_LIMIT_EXCEEDED', 'IDLENESS_LIMIT_EXCEEDED', 'SECURITY_VIOLATED', 'CRASHED', 'INPUT_PREPARATION_CRASHED', 'SKIPPED', 'REJECTED']);
    function url(value, base) {
      try {
        const parsed = new URL(value, base);
        return origins.has(parsed.origin) && !parsed.username && !parsed.password ? parsed : null;
      } catch { return null; }
    }
    function context(value, owner) {
      const page = url(value);
      if (!page || !handle(owner) || [...page.searchParams.keys()].some(k => !((k === 'locale' && ['en', 'ru'].includes(page.searchParams.get(k))) || (k === 'mobile' && ['true', 'false'].includes(page.searchParams.get(k)))) || page.searchParams.getAll(k).length !== 1)) return null;
      const contest = /^\/contest\/([1-9]\d{0,15})\/my(?:\/page\/[1-9]\d*)?\/?$/.exec(page.pathname);
      if (contest && id(contest[1])) return { contestId: id(contest[1]), owner: handle(owner), href: page.href };
      const submissions = /^\/submissions\/([^/]+)(?:\/page\/[1-9]\d*)?\/?$/.exec(page.pathname);
      if (!submissions) return null;
      try {
        return handle(decodeURIComponent(submissions[1])) === handle(owner) ? { contestId: null, owner: handle(owner), href: page.href } : null;
      } catch { return null; }
    }
    function profile(value, base) {
      const parsed = url(value, base), match = parsed && /^\/profile\/([^/]+)\/?$/.exec(parsed.pathname);
      try { return match ? handle(decodeURIComponent(match[1])) : ''; } catch { return ''; }
    }
    function rowKey(value) {
      if (!value || typeof value !== 'object' || Array.isArray(value) || Object.keys(value).length !== 3 ||
          !number(value.id) || !number(value.contestId) || !problemIndex(value.index)) return null;
      return `${value.id}:${value.contestId}:${value.index}`;
    }
    function validSample(sample, row) {
      return !!sample && sample.id === row.id && sample.contestId === row.contestId && sample.index === row.index &&
        ['TESTS', 'PRETESTS'].includes(sample.testset) && (sample.verdict === 'TESTING' || finalVerdicts.has(sample.verdict)) &&
        Number.isSafeInteger(sample.passed) && sample.passed >= 0 && sample.passed <= 100000 &&
        Number.isSafeInteger(sample.created) && sample.created > 0 && sample.created <= 253402300799000;
    }
    return Object.freeze({ url, context, profile, handle, number, id, problemIndex, rowKey, validSample });
  })();
    const attr = 'data-cc-api-progress', interval = 2010, lifetime = 120000, hintAge = 7000;
    const records = new Map(), seenFinal = new Set(), cycles = new Map();
    let pending = null, ticket = 0, observer = null;
    const mono = () => performance.now();
    function clearHint(r) { r.cell.removeAttribute(attr); r.hintAt = -Infinity; }
    function clearAll() { for (const r of records.values()) clearHint(r); }
    function owner() {
      const links = [...document.querySelectorAll('#header .lang-chooser a[href]')];
      const names = new Set(links.map(a => S.profile(a.getAttribute('href'), location.href)).filter(Boolean));
      const logout = links.some(a => {
        const target = S.url(a.getAttribute('href'), location.href);
        return target && /^\/logout\/?$/.test(target.pathname);
      });
      return logout && names.size === 1 ? [...names][0] : '';
    }
    function contestSafe(ctx) {
      if (ctx.contestId === null) return true;
      // The contest's own sidebar must not indicate a scored/active round.
      // The API independently enforces PRACTICE even when no sidebar exists.
      const phase = document.querySelector('.contest-state-phase')?.textContent.trim().replace(/\s+/g, ' ');
      return !phase || /^(?:contest is over|contest is finished|finished|practice|соревнование завершено|соревнование окончено|завершено|дорешивание)$/i.test(phase);
    }
    function descriptor(row, ctx) {
      const id = S.id(row.getAttribute('data-submission-id'));
      if (!id) return null;
      const memberId = value => value === null ? null : /^\s*;?([1-9]\d*);?\s*$/.exec(value)?.[1] || '';
      const members = memberId(row.getAttribute('partymemberids'));
      if (members === '') return null;
      const links = [...row.querySelectorAll('td.status-party-cell a[href]')]
        .map(a => S.profile(a.getAttribute('href'), location.href)).filter(Boolean);
      if (links.length !== 1 || links[0] !== ctx.owner) return null;
      const source = row.querySelector('td.id-cell a[href]'), problem = row.querySelector('td[data-problemid] a[href]');
      const subURL = source && S.url(source.getAttribute('href'), location.href), problemURL = problem && S.url(problem.getAttribute('href'), location.href);
      const sub = subURL && /^\/contest\/([1-9]\d{0,15})\/submission\/([1-9]\d{0,15})\/?$/.exec(subURL.pathname);
      const prob = problemURL && /^(?:\/contest\/([1-9]\d{0,15})\/problem\/|\/problemset\/problem\/([1-9]\d{0,15})\/)([A-Za-z0-9]{1,8})\/?$/.exec(problemURL.pathname);
      const contestId = sub && S.id(sub[1]), index = prob && S.problemIndex(prob[3]);
      if (!contestId || S.id(sub[2]) !== id || !index || S.id(prob[1] || prob[2]) !== contestId ||
          ctx.contestId !== null && ctx.contestId !== contestId) return null;
      const cell = row.querySelector('td.status-verdict-cell[submissionid]');
      if (!cell || S.id(cell.getAttribute('submissionid')) !== id) return null;
      const wrapper = cell.querySelector('.submissionVerdictWrapper');
      if (wrapper && (S.id(wrapper.getAttribute('submissionid')) !== id || wrapper.getAttribute('contesttype') !== 'CF')) return null;
      const partyIds = [members, memberId(cell.getAttribute('partymemberids')), wrapper ? memberId(wrapper.getAttribute('partymemberids')) : null].filter(v => v !== null);
      if (partyIds.includes('') || new Set(partyIds).size > 1) return null;
      const state = cell.getAttribute('waiting');
      if (state === 'false') { seenFinal.add(id); cycles.delete(id); return null; }
      if (state !== 'true' || cell.querySelector('.verdict-accepted,.verdict-rejected,.verdict-wrong-answer')) return null;
      const verdict = cell.querySelector('.verdict-waiting,.verdict-running,.verdict-testing');
      if (!verdict) return null;
      const code = wrapper?.getAttribute('submissionverdict') || '';
      if (code && !['TESTING', 'WAITING', 'RUNNING', 'SUBMITTED'].includes(code)) return null;
      const judged = cell.querySelector('.verdict-format-judged')?.textContent.trim();
      const nativeNumber = /^\d{1,6}$/.test(judged || '') ? Number(judged) : null;
      return { id, contestId, index, row, cell, verdict, nativeNumber,
        code, fingerprint: code + '\n' + cell.textContent.trim().replace(/\s+/g, ' ') };
    }
    function newRecord(info, now, prior) {
      let cycle = cycles.get(info.id);
      if (!cycle) { cycle = { born: now, done: false, blocked: false }; cycles.set(info.id, cycle); }
      // A replacement row or an out-of-order pending push must not restart
      // the two-minute budget, or resume a completed API cycle. Only a native
      // final→pending transition clears this per-document in-memory marker.
      return { ...info, cycle, born: cycle.born, lastNative: now, hintAt: -Infinity,
        rejudge: seenFinal.has(info.id) || !!prior?.done, stopped: cycle.blocked, done: cycle.done, sawTesting: false, last: null };
    }
    function observeRows(ctx, now) {
      const found = new Map(), duplicates = new Set(), seen = new Set();
      for (const row of document.querySelectorAll('tr[data-submission-id]')) {
        const id = S.id(row.getAttribute('data-submission-id'));
        if (id && seen.has(id)) duplicates.add(id);
        if (id) seen.add(id);
        const info = descriptor(row, ctx);
        if (info) found.set(info.id, info);
      }
      for (const id of duplicates) found.delete(id);
      for (const [id, r] of records) {
        if (!found.has(id)) { clearHint(r); records.delete(id); }
      }
      for (const [id, info] of found) {
        const r = records.get(id);
        if (!r || r.row !== info.row || r.cell !== info.cell || r.contestId !== info.contestId || r.index !== info.index ||
            seenFinal.has(id) && !r.rejudge) {
          if (r) clearHint(r);
          records.set(id, newRecord(info, now, r));
        } else if (r.nativeNumber !== null && info.nativeNumber !== null && info.nativeNumber < r.nativeNumber ||
            r.code === 'TESTING' && ['WAITING', 'SUBMITTED'].includes(info.code) && info.nativeNumber === null) {
          // A visible reset is a potential rejudge: never reuse an earlier API final.
          clearHint(r); seenFinal.add(id);
          records.set(id, newRecord(info, now, r));
        } else if (r.verdict !== info.verdict || r.fingerprint !== info.fingerprint) {
          const monotonicFinal = r.done && r.last && info.nativeNumber !== null &&
            (r.nativeNumber === null || info.nativeNumber >= r.nativeNumber) && info.nativeNumber <= r.last.passed + 1;
          if (!monotonicFinal) {
            clearHint(r);
            // Do not re-paint an old final if the native change is ambiguous.
            if (r.done) r.last = null;
          }
          // A completed API result stays stopped until a distinctly new
          // native verdict cycle is observed; monotonic intermediate push
          // progress cannot erase the already reported auxiliary result.
          Object.assign(r, info, { lastNative: now });
        }
      }
    }
    function label(r, sample) {
      const ru = document.documentElement.lang.toLowerCase().startsWith('ru') || new URL(location.href).searchParams.get('locale') === 'ru', pre = sample.testset === 'PRETESTS';
      if (sample.verdict === 'TESTING') {
        if (sample.passed <= 0 || r.nativeNumber !== null && sample.passed <= r.nativeNumber) return '';
        return ru ? `API: ${pre ? 'предтесты' : 'тесты'} — пройдено ${sample.passed}`
          : `API: ${sample.passed} ${pre ? 'pretests' : 'tests'} passed`;
      }
      if (sample.verdict === 'OK') return ru ? (pre ? 'API: предтесты пройдены' : 'API: решение принято')
        : (pre ? 'API: pretests passed' : 'API: Accepted');
      const verdicts = { FAILED: 'Failed', COMPILATION_ERROR: 'CE', RUNTIME_ERROR: 'RE', WRONG_ANSWER: 'WA',
        PRESENTATION_ERROR: 'PE', TIME_LIMIT_EXCEEDED: 'TLE', MEMORY_LIMIT_EXCEEDED: 'MLE', IDLENESS_LIMIT_EXCEEDED: 'ILE',
        SECURITY_VIOLATED: 'Security violation', CRASHED: 'Crashed', INPUT_PREPARATION_CRASHED: 'Input error', SKIPPED: 'Skipped', REJECTED: 'Rejected' };
      const text = verdicts[sample.verdict];
      return text ? `API: ${text}${pre ? (ru ? ' (предтесты)' : ' (pretests)') : ''}` : '';
    }
    function accept(r, sample, now) {
      if (!S.validSample(sample, r) || r.stopped || r.done) return;
      const age = Date.now() - sample.created;
      if (age < -5000) return;
      if (r.last && (r.last.testset === 'TESTS' && sample.testset === 'PRETESTS' ||
          r.last.testset === sample.testset && sample.passed < r.last.passed)) return;
      if (sample.verdict !== 'TESTING') {
        // A stale final cached by the API from an earlier rejudge is not this
        // verdict. Require a fresh submission or testing observed this cycle.
        if (!r.sawTesting && (r.rejudge || age > lifetime)) return;
        r.done = true;
        r.cycle.done = true;
      } else r.sawTesting = true;
      r.last = sample;
      const text = label(r, sample);
      if (text) { r.cell.setAttribute(attr, text); r.hintAt = now; }
      else clearHint(r);
    }
    function activeContext() {
      if (document.hidden || document.visibilityState === 'hidden' || location.href !== href) return null;
      const ctx = S.context(location.href, owner());
      return ctx && ctx.owner === linked && contestSafe(ctx) ? ctx : null;
    }
    function scan() {
      const ctx = activeContext(), now = mono();
      if (!ctx) { suppress(); return []; }
      observeRows(ctx, now);
      const eligible = [];
      for (const r of records.values()) {
        if (now - r.born >= lifetime) { r.stopped = true; clearHint(r); continue; }
        if (r.cell.hasAttribute(attr) && !r.done && now - r.hintAt >= hintAge) clearHint(r);
        if (r.stopped) continue;
        if (r.done) {
          if (now - r.lastNative >= interval && r.last && !r.cell.hasAttribute(attr)) {
            const text = label(r, r.last);
            if (text) { r.cell.setAttribute(attr, text); r.hintAt = now; }
          }
          continue;
        }
        if (now - r.lastNative >= interval) eligible.push(r);
      }
      return eligible.sort((a,b) => b.id-a.id).slice(0,30);
    }
    function begin() {
      if (observer) return;
      observer = new MutationObserver(changes => {
        for (const change of changes) if (change.type === 'attributes' && change.attributeName === 'waiting' && change.oldValue === 'false') {
          const row = change.target.closest('tr[data-submission-id]'), id = row && S.id(row.getAttribute('data-submission-id'));
          if (id) { seenFinal.add(id); cycles.delete(id); const prior = records.get(id); if (prior) { clearHint(prior); records.delete(id); } }
        }
        scan();
      });
      observer.observe(document.documentElement, {subtree:true,childList:true,characterData:true,attributes:true,attributeOldValue:true,
        attributeFilter:['href','waiting','submissionverdict','submissionid','data-submission-id','contesttype','partymemberids','class']});
    }
    function probe() {
      if (!activeContext()) { suppress(); return null; }
      begin(); const selected=scan();
      if (!selected.length) { pending=null; return null; }
      const snapshots=selected.map(r=>({r,fingerprint:r.fingerprint,verdict:r.verdict,lastNative:r.lastNative}));
      pending={ticket:++ticket,snapshots};
      return {handle:linked,ticket,rows:selected.map(({id,contestId,index})=>({id,contestId,index}))};
    }
    function apply(value) {
      if (!activeContext()) { suppress(); return null; }
      if (!pending || !value || value.ticket !== pending.ticket) return null;
      const snapshots=pending.snapshots;pending=null;scan();const at=mono(),reply=value.reply;
      if (reply?.status==='ok' && Array.isArray(reply.rows)) {
        for (const snap of snapshots) {
          const r=snap.r;
          if(records.get(r.id)!==r || r.fingerprint!==snap.fingerprint || r.verdict!==snap.verdict || r.lastNative!==snap.lastNative ||
             r.stopped || r.done || at-r.born>=lifetime)continue;
          if(Array.isArray(reply.blocked)&&reply.blocked.includes(r.id)){r.stopped=true;r.cycle.blocked=true;clearHint(r);continue;}
          const matches=reply.rows.filter(s=>s?.id===r.id);
          if(matches.length===1)accept(r,matches[0],at);
        }
      } else if(reply?.status!=='busy') {
        for(const snap of snapshots)if(records.get(snap.r.id)===snap.r)clearHint(snap.r);
      }
      return null;
    }
    function suppress() {
      pending=null; clearAll();
      // While paused the native site can finish and rejudge without this
      // observer, even returning to exactly the same pending fingerprint.
      // Never restore a cached final or rely on pre-pause TESTING evidence.
      // Keep the original deadline and completed-cycle stop marker.
      for (const r of records.values()) { seenFinal.add(r.id); r.rejudge=true; r.last=null; r.sawTesting=false; }
    }
    function clear() { observer?.disconnect(); observer=null; suppress(); }
    return {token,href,linked,probe,apply,clear};
  }
  let state=window[key];
  if (action==='clear') { if(state?.token===token && state.href===href)state.clear(); return null; }
  if (action!=='probe' && action!=='apply') return null;
  if (!state || state.token!==token || state.href!==href || state.linked!==linked) {
    if(action!=='probe')return null;
    if(state?.clear)state.clear(); state=create();
    // This is only JS presentation state: no exposed native interface.
    try{Object.defineProperty(window,key,{value:state,writable:true,configurable:true});}catch{return null;}
  }
  return action==='probe'?state.probe():state.apply(argument);
})
