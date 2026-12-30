const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict');
const location=new URL('https://codeforces.com/enter');
const box={name:'remember',type:'checkbox',checked:false,disabled:false,dataset:{},getClientRects:()=>[1],
 labels:[{innerText:'Remember me for a month'}],form:{action:location.href,method:'post'}};
const document={head:{},documentElement:{dataset:{},classList:{toggle(){}}},getElementById:()=>true,
 querySelector:s=>s.includes('viewport')?{}:null,querySelectorAll:s=>s.includes('checkbox')?[box]:[]};
// The real WebView provides MutationObserver. This plain-object form fixture
// has no DOM mutation delivery, but records/release subscriptions faithfully.
const observers=new Set();
class MutationObserver {
 constructor(callback){this.callback=callback;this.target=null;this.options=null;}
 observe(target,options){this.target=target;this.options=options;observers.add(this);}
 disconnect(){this.target=null;this.options=null;observers.delete(this);}
}
const apply=vm.runInNewContext(fs.readFileSync(__dirname+'/../assets/theme.js','utf8'),{location,document,URL,MutationObserver});
const test=()=>apply('','dark');
test();assert.equal(box.checked,false);
box.checked=true;test();assert.equal(box.checked,true);box.checked=false;
box.dataset={};box.form.action='https://invalid.example/enter';test();assert.equal(box.checked,false);
box.form.action=location.href;box.name='accept';box.labels[0].innerText='Accept terms';test();assert.equal(box.checked,false);
box.name='remember';box.labels[0].innerText='Запомнить меня';box.disabled=true;test();assert.equal(box.checked,false);
box.disabled=false;test();assert.equal(box.checked,false);
box.checked=false;box.dataset={};location.pathname='/contestRegistration/42';test();assert.equal(box.checked,false);
assert.equal(observers.size,1,'repeated theme application must not duplicate native editor observers');
for(const observer of observers){assert.equal(observer.target,document);observer.disconnect();}
assert.equal(observers.size,0);
console.log('PASS remember, 7 checks');
