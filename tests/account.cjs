const fs=require('node:fs'), vm=require('node:vm'), assert=require('node:assert/strict');
const location=new URL('https://codeforces.com/contests?locale=en');
let logged=true;
const row=(id,innerText,href)=>({
  getAttribute:()=>String(id),
  lastElementChild:{innerText,querySelectorAll:()=>href?[new URL(href,location)]:[]}
});
const rows=[
  row(42,'Register » x20','/contestRegistration/42?locale=en'),
  row(43,'Registration completed x100'),
  row(44,'Зарегистрирован(а) ×80'),
  row(45,'До регистрации 00:00:05'),
  row(46,'Регистрация завершена'),
  row(47,'Registration closed'),
  row(48,'Registered x7'),
  row(49,'Register','https://invalid.example/contestRegistration/49'),
  row(50,'Register','/contestRegistration/501'),
  row(51,'Register','/contestRegistration/51/')
];
const document={
  querySelector(s){
    assert.equal(s,'#header .lang-chooser');
    return {querySelector:q=>q.includes('/profile/')?(logged?{pathname:'/profile/tester'}:null):{}};
  },
  querySelectorAll(s){assert.equal(s,'tr[data-contestid]');return rows}
};
const read=vm.runInNewContext(fs.readFileSync(__dirname+'/../assets/account.js','utf8'),{document,location});
const result=()=>JSON.parse(JSON.stringify(read()));
assert.deepEqual(result(),{handle:'tester',joined:['43','44','48'],open:['42','51'],seen:['42','43','44','45','47','48','51']});
location.pathname='/contestRegistration/42';
assert.equal(read({click:true,id:42,handle:'tester'}),null);
location.pathname='/contests/';
rows[0]=row(42,'Зарегистрирован x100');
assert.deepEqual(result().joined,['42','43','44','48']);
logged=false;assert.deepEqual(result(),{login:true});
location.host='invalid.example';assert.equal(read(),null);
console.log('PASS read-only status, 10 rows, manual confirmation, sign-out, foreign origin');
