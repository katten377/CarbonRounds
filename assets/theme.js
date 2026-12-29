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
  // The site owns expiration. Never read or copy credentials.
  if(/^\/enter\/?$/.test(location.pathname)){
    for(const box of document.querySelectorAll('input[type="checkbox"]')){
      if(!box.form || box.disabled || box.dataset.crSeen || !box.getClientRects().length) continue;
      const action=new URL(box.form.action,location.href);
      if(action.origin!==location.origin || !/^\/enter\/?$/.test(action.pathname) ||
         box.form.method.toLowerCase()!=='post') continue;
      const label=Array.from(box.labels||[],l=>l.innerText).join(' ').trim();
      if(!/^remember(?:me|on)?$/i.test(box.name) && !/^(?:remember me|запомнить меня)/i.test(label)) continue;
      box.dataset.crSeen='1';
      box.checked=true;
    }
  }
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
  const header=document.querySelector('#header');
  if(shell)shell.dataset.fxShell='on';
  if(header)header.dataset.fxHeader='on';
  document.querySelector('#body > #page')?.classList.add('fx-workspace');
  document.querySelector('#body > .menu-box')?.classList.add('fx-site-nav');
  function bellIcon(header) {
    const native=header.querySelector('.header-bell__img,.header-bell > img,.header-bell img[src*="bell" i],.lang-chooser img[src*="bell" i],.lang-chooser img[src*="/notification" i]')||
      header.querySelector('.header-bell > :is(i,svg):not(.fx-bell-icon)');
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
    control?.classList.add('fx-bell-control');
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
    link?.classList.add('fx-brand');
    if(link?.parentElement!==header)link?.parentElement?.classList.add('fx-brand-slot');
    const banner=document.createElement('span');
    banner.className='cr-brand';
    banner.textContent='Codeforces';
    logo.insertAdjacentElement('afterend',banner);
    logo.classList.add('fx-native-logo');
  }
  document.querySelectorAll('tr[data-contestid]').forEach(row=>{
    if(root.classList.contains('cr-list') && row.cells.length===6 && row.cells[0].tagName==='TD')
      row.closest('table')?.classList.add('cr-rounds');
    const cell=row.lastElementChild;
    if(cell && /^(?:Registration completed|Registered|Зарегистрирован(?:\(а\)|а)?)(?=\s|$|x)/i.test(cell.innerText.trim()))
      cell.classList.add('cr-joined');
  });
})
