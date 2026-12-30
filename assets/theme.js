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
  // The native blog listing heading has inline black !important. Adapt only
  // that same-origin linked header in dark mode, never the authored article.
  // CarbonStyle injects on both commit and finish, so keep one owned style
  // snapshot per document and restore it on light mode or a changed heading.
  const blogKey=Symbol.for('CarbonRounds.blogHeading');
  const blogPath=location.pathname.match(/^\/blog\/([^/]+)(?:\/page\/\d+)?\/?$/i);
  const blogHome=blogPath?('/blog/'+blogPath[1]).toLowerCase():null;
  const blogHeading=mode==='dark'&&blogHome&&shell?
    [...shell.querySelectorAll('#pageContent > div > div > h3 > a[href]')].find(a=>
      a.origin===location.origin && a.pathname.replace(/\/$/,'').toLowerCase()===blogHome &&
      !a.closest('.topic,.ttypography')):null;
  const ownsBlogColor=state=>state.heading.style.getPropertyValue('color')==='var(--text)' &&
    state.heading.style.getPropertyPriority('color')==='important';
  const previousBlog=root[blogKey];
  if(previousBlog && (previousBlog.heading!==blogHeading || !ownsBlogColor(previousBlog))){
    if(ownsBlogColor(previousBlog)){
      if(previousBlog.heading.getAttribute('style')===previousBlog.applied)
        previousBlog.heading.setAttribute('style',previousBlog.style);
      else previousBlog.heading.style.setProperty('color',previousBlog.color,previousBlog.priority);
    }
    delete root[blogKey];
  }
  if(blogHeading && !root[blogKey]){
    const color=blogHeading.style.getPropertyValue('color');
    const priority=blogHeading.style.getPropertyPriority('color');
    if(['black','rgb(0, 0, 0)'].includes(color) && priority==='important'){
      const saved={heading:blogHeading,style:blogHeading.getAttribute('style'),color,priority};
      blogHeading.style.setProperty('color','var(--text)','important');
      saved.applied=blogHeading.getAttribute('style');
      root[blogKey]=saved;
    }
  }
  const header=document.querySelector('#header');
  if(shell)shell.dataset.fxShell='on';
  if(header)header.dataset.fxHeader='on';
  const work=document.querySelector('#body > #page');if(work)work.classList.add('fx-workspace');
  const nav=document.querySelector('#body > .menu-box');if(nav)nav.classList.add('fx-site-nav');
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
})
