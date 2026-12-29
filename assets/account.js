(function inspect() {
  if (location.origin !== 'https://codeforces.com') return null;
  const header = document.querySelector('#header .lang-chooser');
  if (!header) return null;
  const profile = header.querySelector('a[href^="/profile/"]');
  if (!profile) return header.querySelector('a[href^="/enter"]') ? {login:true} : null;
  const handle = profile.pathname.split('/')[2];
  if (!/^[a-zA-Z0-9_.-]{1,64}$/.test(handle)) return null;
  if (location.pathname === '/contests' || location.pathname === '/contests/') {
    const joined = [], open = [], seen = [];
    for (const row of document.querySelectorAll('tr[data-contestid]')) {
      const id = Number(row.getAttribute('data-contestid'));
      const cell = row.lastElementChild;
      if (!id || !cell) continue;
      const label = (cell.innerText || cell.textContent || '').replace(/\s+/g,' ').trim();
      const completed = /^(?:Registration completed|Registered|Зарегистрирован(?:\(а\)|а)?)(?=\s|$|x|×)/i.test(label);
      const register = [...cell.querySelectorAll('a[href]')].some(a =>
          a.origin === location.origin && a.pathname.replace(/\/$/, "") === '/contestRegistration/'+id);
      if (completed) joined.push(String(id));
      else if (register) open.push(String(id));
      else if (!/^(?:Before registration|До регистрации|Registration closed|Регистрация закрыта)/i.test(label)) continue;
      seen.push(String(id));
    }
    return {handle,joined,open,seen};
  }
  return null;
})
