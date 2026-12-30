((css,mode,accent)=>{
  if(location.origin!=='https://codeforces.com' || !document.head) return;
  const root=document.documentElement;
  Object.assign(root.dataset,{fluxTheme:mode,fluxLayout:'stock',fluxAccent:['amber','mist','steel','brick','mint'].includes(accent)?accent:'amber',fxPrefsReady:'on'});
  if(!document.getElementById('carbon-rounds-css')){
    const sheet=document.createElement('style');
    sheet.id='carbon-rounds-css';
    sheet.textContent=css;
    document.head.append(sheet);
  }
  let viewport=document.querySelector('meta[name=viewport]');
  if(!viewport){
    viewport=document.createElement('meta');
    viewport.name='viewport';
    document.head.append(viewport);
  }
  viewport.content='width=device-width, initial-scale=1';
  // Preserve the site/user choice of session duration.
  const formPage=/^\/(?:contestRegistration\/\d+|enter|register)\/?$/.test(location.pathname);
  root.classList.toggle('cr-form',formPage);
  root.classList.toggle('cr-list',/^\/contests\/?$/.test(location.pathname));
  if(formPage) {
    for(const el of document.querySelectorAll('#pageContent, #pageContent form, #content form, form[action*="contestRegistration"]')){
      for(let node=el;node && node!==document.body;node=node.parentElement){
        node.classList.add('cr-flow');
      }
    }
  }
  const shell=document.querySelector('#body');
  // The native blog heading has inline black !important and can arrive or
  // change after both CarbonStyle commit/finish injections. Own one scoped
  // observer per dark listing document, never observing authored article work.
  const blogKey=Symbol.for('CarbonRounds.blogHeading');
  const blogListing=/^\/blog\/([^/]+)(?:\/page\/\d+)?\/?$/i;
  function watchBlogHeading(){
    const selector='#body #pageContent > div > div > h3 > a[href]';
    let saved=null;
    function findHeading(){
      const path=location.pathname.match(blogListing);
      if(!path || root.dataset.fluxTheme!=='dark')return null;
      const home=('/blog/'+path[1]).toLowerCase();
      return [...root.querySelectorAll(selector)].find(a=>
        a.origin===location.origin && a.pathname.replace(/\/$/,'').toLowerCase()===home &&
        !a.closest('.topic,.ttypography'));
    }
    const ownsColor=state=>state.heading.style.getPropertyValue('color')==='var(--text)' &&
      state.heading.style.getPropertyPriority('color')==='important';
    function restore(){
      if(saved && ownsColor(saved)){
        if(saved.heading.getAttribute('style')===saved.applied)
          saved.heading.setAttribute('style',saved.style);
        else saved.heading.style.setProperty('color',saved.color,saved.priority);
      }
      saved=null;
    }
    function sync(){
      const heading=findHeading();
      if(saved && (saved.heading!==heading || !ownsColor(saved)))restore();
      if(!heading || saved)return;
      const color=heading.style.getPropertyValue('color');
      const priority=heading.style.getPropertyPriority('color');
      if(!['black','rgb(0, 0, 0)'].includes(color) || priority!=='important')return;
      saved={heading,style:heading.getAttribute('style'),color,priority};
      heading.style.setProperty('color','var(--text)','important');
      saved.applied=heading.getAttribute('style');
    }
    const changes=new MutationObserver(records=>{
      if(root.dataset.fluxTheme!=='dark')return;
      if(saved && (!root.contains(saved.heading) || !ownsColor(saved)))return sync();
      if(records.some(({type,target})=>{
        if(target.nodeType!==1)return false;
        if(type==='attributes')return target===saved?.heading || target.matches(selector);
        return !target.closest('.topic,.ttypography') &&
          (!target.closest('#pageContent') || target.matches('#pageContent,#pageContent > div,#pageContent > div > div,#pageContent > div > div > h3'));
      }))sync();
    });
    changes.observe(root,{childList:true,subtree:true,attributes:true,attributeFilter:['href','style']});
    return {sync,clear(){changes.disconnect();restore();}};
  }
  if(mode==='dark' && blogListing.test(location.pathname)){
    if(!root[blogKey])root[blogKey]=watchBlogHeading();
    root[blogKey].sync();
  }else if(root[blogKey]){
    root[blogKey].clear();
    delete root[blogKey];
  }
  const header=document.querySelector('#header');
  if(shell)shell.dataset.fxShell='on';
  if(header)header.dataset.fxHeader='on';
  const work=document.querySelector('#body > #page');if(work)work.classList.add('fx-workspace');
  const nav=document.querySelector('#body > .menu-box');if(nav)nav.classList.add('fx-site-nav');
  // The trusted WebView receives the same bundled script on commit-visible
  // and page-finished. Use one watcher per document, including a shell/nav
  // or search input inserted later by native Codeforces code.
  const iconEngine=globalThis.CarbonRoundsIcons;
  if(iconEngine?.watch) {
    const iconKey=Symbol.for('CarbonRounds.icons');
    let state=root[iconKey];
    if(!state) {
      state={shell:null,nav:null,search:null,watcher:null};
      state.bind=()=>{
        if(root!==document.documentElement){
          state.watcher?.clear();
          state.watcher=null;
          state.observer?.disconnect();
          return;
        }
        const nextShell=document.querySelector('#body');
        const nextNav=nextShell?.querySelector(':scope > .menu-box')||null;
        const nextSearch=nextNav?.querySelector('form[action*="/search"]')?.querySelector('input.search,input[type=search]')||null;
        if(state.shell===nextShell && state.nav===nextNav && state.search===nextSearch)return;
        state.watcher?.clear();
        state.shell=nextShell;
        state.nav=nextNav;
        state.search=nextSearch;
        state.watcher=null;
        if(nextShell) {
          nextShell.dataset.fxShell='on';
          if(nextNav)nextNav.classList.add('fx-site-nav');
          state.watcher=iconEngine.watch(nextShell,nextNav);
        }
      };
      // Only child-list changes can replace these structural native nodes.
      // Cheap identity comparison prevents rebinding on SVG's own mutations.
      state.observer=new MutationObserver(records=>{
        if(!state.shell?.isConnected || (state.nav&&!state.nav.isConnected) ||
           (state.search&&!state.search.isConnected) || records.some(record=>
          [...record.addedNodes,...record.removedNodes].some(node=>
            node.nodeType===1 && (node.matches('#body,.menu-box,form[action*="/search"],input.search,input[type=search]') ||
              !!node.querySelector('#body,.menu-box,form[action*="/search"],input.search,input[type=search]')))))
          state.bind();
      });
      state.observer.observe(document,{subtree:true,childList:true});
      root[iconKey]=state;
    }
    state.bind();
  }
  function bellIcon(header) {
    const native=header.querySelector('.header-bell__img,.header-bell > img,.header-bell img[src*="bell" i],.lang-chooser img[src*="bell" i],.lang-chooser img[src*="/notification" i]')||
      header.querySelector('.header-bell > i:not(.fx-bell-icon),.header-bell > svg:not(.fx-bell-icon)');
    if(!native || header.querySelector('.fx-bell-icon'))return;
    const control=native.closest('.header-bell,button,a,[role=button]');
    const hasCount=!!native.querySelector('[class*="count"],[class*="badge"]');
    const skin=hasCount?'fx-bell-surface':'fx-bell-native';
    const ns='http://www.w3.org/2000/svg';
    const icon=document.createElementNS(ns,'svg'), path=document.createElementNS(ns,'path');
    icon.setAttribute('class','fx-bell-icon');
    icon.setAttribute('viewBox','0 0 20 20');
    icon.setAttribute('aria-hidden','true');
    path.setAttribute('d','M4.6 14.5h10.8c-1.1-.9-1.6-2-1.6-4.1V8.6a3.8 3.8 0 0 0-7.6 0v1.8c0 2.1-.5 3.2-1.6 4.1ZM8.1 16.3a2 2 0 0 0 3.8 0M10 3v1.7');
    path.setAttribute('fill','none');
    path.setAttribute('stroke','currentColor');
    path.setAttribute('stroke-width','1.5');
    path.setAttribute('stroke-linecap','round');
    path.setAttribute('stroke-linejoin','round');
    icon.append(path);
    native.classList.add(skin);
    if(control)control.classList.add('fx-bell-control');
    if(hasCount)native.prepend(icon);else native.after(icon);

  }
  if(header && !header.dataset.crBell){
    header.dataset.crBell='on';
    bellIcon(header);
    new MutationObserver(()=>bellIcon(header)).observe(header,{childList:true,subtree:true});
  }
  const logo=document.querySelector('#header img[src*="codeforces-logo"],#header img[alt*="codeforces" i]');
  if(logo && !document.querySelector('.cr-brand')){
    const link=logo.closest('a');
    if(link)link.classList.add('fx-brand');
    if(link && link.parentElement && link.parentElement!==header)link.parentElement.classList.add('fx-brand-slot');
    const banner=document.createElement('span');
    banner.className='cr-brand';
    banner.textContent='Codeforces';
    logo.insertAdjacentElement('afterend',banner);
    logo.classList.add('fx-native-logo');
  }
  document.querySelectorAll('tr[data-contestid]').forEach(row=>{
    if(root.classList.contains('cr-list') && row.cells.length===6 && row.cells[0].tagName==='TD')
      {const table=row.closest('table');if(table)table.classList.add('cr-rounds');}
    const cell=row.lastElementChild;
    if(cell && /^(?:Registration completed|Registered|Зарегистрирован(?:\(а\)|а)?)(?=\s|$|x)/i.test(cell.innerText.trim()))
      cell.classList.add('cr-joined');
  });
  // Legacy jquery.wysiwyg writes a separate same-origin document. Only style
  // the native message composer; head-only CSS never enters body.innerHTML.
  if(!root.dataset.crMessageEditor) {
    root.dataset.crMessageEditor='on';
    const selector='#facebox .send-talk-form div.wysiwyg > iframe';
    const editors=new Map();
    const editorCSS=`:root, body { color-scheme: dark; background: #191b1e !important; color: #d8dade !important; }
body { border-color: #191b1e !important; }
a:any-link { color: #7cbded; }
::selection { color: #d8dade; background: #35331e; }`;
    const dark=()=>root.dataset.fluxTheme==='dark';
    function localEditor(frame) {
      const src=(frame.getAttribute('src')||'').trim().toLowerCase();
      return frame.isConnected && frame.matches(selector) && !frame.hasAttribute('srcdoc') &&
        (src===''||src==='about:blank'||/^javascript:false;?$/.test(src));
    }
    function clear(entry) {
      entry.style?.remove();
      entry.style=null;
    }
    function apply(frame,entry) {
      if(!dark()||!localEditor(frame)){clear(entry);return;}
      let doc;
      try{doc=frame.contentDocument;}catch{clear(entry);return;}
      if(!doc?.head){clear(entry);return;}
      if(entry.style?.isConnected&&entry.style.ownerDocument===doc)return;
      clear(entry);
      const style=doc.createElement('style');
      style.dataset.crEditorStyle='on';
      style.textContent=editorCSS;
      doc.head.append(style);
      entry.style=style;
    }
    function sync() {
      for(const [frame,entry] of editors) {
        if(!dark()||!localEditor(frame)) {
          clear(entry);
          frame.removeEventListener('load',entry.onLoad);
          editors.delete(frame);
        }
      }
      if(!dark())return;
      for(const frame of document.querySelectorAll(selector)) {
        if(!localEditor(frame))continue;
        let entry=editors.get(frame);
        if(!entry) {
          entry={style:null,onLoad:()=>apply(frame,entry)};
          editors.set(frame,entry);
          frame.addEventListener('load',entry.onLoad);
        }
        apply(frame,entry);
      }
    }
    const relevant=node=>node.nodeType===1&&
      (node.matches('iframe,div.wysiwyg,#facebox,.send-talk-form')||!!node.querySelector('iframe,div.wysiwyg,#facebox,.send-talk-form'));
    const observer=new MutationObserver(records=>{
      if(records.some(record=>record.type==='attributes'?
        record.target===root||record.target.matches(selector)||editors.has(record.target):
        [...record.addedNodes,...record.removedNodes].some(relevant)))sync();
    });
    observer.observe(document,{subtree:true,childList:true,attributes:true,attributeFilter:['data-flux-theme','src','srcdoc']});
    sync();
  }

  // The actual native Gym filter/search forms move before the long contest list
  // only at mobile widths. CarbonStyle may inject before body/late panels exist
  // and again on commit/finish: one per-document watcher handles both safely.
  function mountRoundsGymFilter(root) {
    const key=Symbol.for('CarbonRounds.gymFilter');
    const isGym=()=>/^\/gyms(?:\/page\/\d+)?\/?$/.test(location.pathname);
    if(root[key]){root[key].sync();return;}
    if(!isGym())return;
    const win=document.defaultView;
    if(!win)return;
    const mq=win.matchMedia('(max-width: 960px), (max-width: 1024px) and (pointer: coarse)');
    const filterQuery=':scope > .roundbox:has(> #gymContestsFilter > #gym-filter-form)';
    const searchQuery=':scope > .roundbox:has(form.searchContestByNameOrIdForm input[name="searchByNameOrIdQuery"]):has(form.searchContestByProblemForm input[name="searchByProblemQuery"])';
    const tableQuery='#pageContent > .contestList > .contests-table';
    const getForm=form=>form && form.method.toLowerCase()==='get' &&
      [null,'','/gyms'].includes(form.getAttribute('action'));
    const eligible=()=>isGym() && ['dark','light'].includes(root.dataset.fluxTheme) && mq.matches;
    let state=null,queued=false,stopped=false;
    function formsOk(filter,search){
      return filter!==search && getForm(filter.querySelector('#gym-filter-form')) &&
        filter.querySelectorAll('form').length===1 && search.querySelectorAll('form').length===2 &&
        getForm(search.querySelector('form.searchContestByNameOrIdForm')) &&
        getForm(search.querySelector('form.searchContestByProblemForm')) &&
        !!search.querySelector('form.searchContestByNameOrIdForm input[name="searchByNameOrIdQuery"]') &&
        !!search.querySelector('form.searchContestByProblemForm input[name="searchByProblemQuery"]');
    }
    function find(){
      const shell=document.querySelector('#body'),sidebar=shell?.querySelector('#sidebar');
      const filters=sidebar?.querySelectorAll(filterQuery),searches=sidebar?.querySelectorAll(searchQuery);
      const tables=shell?.querySelectorAll(tableQuery);
      if(filters?.length!==1 || searches?.length!==1 || tables?.length!==1)return null;
      const filter=filters[0],search=searches[0],table=tables[0];
      if(!formsOk(filter,search))return null;
      const boxes=[...sidebar.children].filter(box=>box===filter||box===search);
      return boxes.length===2?{sidebar,table,boxes,filter,search}:null;
    }
    function move(boxes,action){
      const focused=document.activeElement,keep=focused&&boxes.some(box=>box.contains(focused));
      action();
      if(keep && focused.isConnected && document.activeElement!==focused)focused.focus({preventScroll:true});
    }
    function restore(){
      if(!state)return;
      const {sidebar,boxes,records}=state;
      state=null;
      // Restore reverse order so a removed anchor can use the next original
      // sibling, including the other native panel which was also relocated.
      move(boxes,()=>{
        for(const {box,anchor,following} of records.slice().reverse()){
          if(box.isConnected&&sidebar.isConnected){
            if(anchor.parentNode===sidebar)anchor.replaceWith(box);
            else sidebar.insertBefore(box,following.find(node=>node.parentNode===sidebar)||null);
          }
          anchor.remove();box.classList.remove('fx-mobile-gym-panel');
        }
      });
    }
    function stillPlaced(){
      if(!state)return false;
      const {sidebar,table,boxes,filter,search}=state;
      return sidebar.isConnected&&table.isConnected&&formsOk(filter,search)&&document.querySelectorAll(tableQuery).length===1 &&
        boxes[0].parentNode===table.parentNode&&boxes[1].parentNode===table.parentNode&&
        boxes[0].nextElementSibling===boxes[1]&&boxes[1].nextElementSibling===table&&
        !sidebar.querySelector(filterQuery)&&!sidebar.querySelector(searchQuery);
    }
    function sync(){
      if(stopped)return;
      if(!eligible()){restore();return;}
      if(stillPlaced())return;
      restore();
      const found=find(); if(!found)return;
      const {sidebar,table,boxes}=found;
      const siblings=[...sidebar.childNodes],records=[];
      state={...found,records};
      move(boxes,()=>{
        for(const box of boxes){
          const anchor=document.createComment('CarbonRounds gym panel');
          records.push({box,anchor,following:siblings.slice(siblings.indexOf(box)+1)});
          box.before(anchor);box.classList.add('fx-mobile-gym-panel');table.before(box);
        }
      });
    }
    function schedule(){
      if(queued||stopped)return;
      queued=true;
      Promise.resolve().then(()=>{queued=false;sync();});
    }
    const structural='#body,#sidebar,#pageContent,.contestList,.contests-table,.roundbox,#gymContestsFilter,#gym-filter-form,form.searchContestByNameOrIdForm,form.searchContestByProblemForm,input[name="searchByNameOrIdQuery"],input[name="searchByProblemQuery"]';
    const relevant=node=>node.nodeType===1&&(node.matches(structural)||!!node.querySelector(structural));
    const observer=new win.MutationObserver(changes=>{
      if(changes.some(change=>change.type==='attributes'?
          change.target===root||change.target.matches(structural):
          [...change.addedNodes,...change.removedNodes].some(relevant) ||
          (state && [state.sidebar,state.table.parentNode].includes(change.target))))schedule();
    });
    observer.observe(document,{subtree:true,childList:true,attributes:true,attributeFilter:['data-flux-theme','class','id','action','method','name']});
    mq.addEventListener('change',sync);win.addEventListener('popstate',sync);
    root[key]={sync,clear(){stopped=true;observer.disconnect();mq.removeEventListener('change',sync);win.removeEventListener('popstate',sync);restore();delete root[key];}};
    sync();
  }
  mountRoundsGymFilter(root);
})
