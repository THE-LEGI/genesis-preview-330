/* Update 78: the page script reads the picture list of a page (srcset) the way browsers do: commas inside an address belong to it.
   Runs the real script against a tiny stand-in page. usage: node host-tests/viewer_files_test.js [out.json] */
const fs=require('fs'),path=require('path'),vm=require('vm');let n=0;
const code=fs.readFileSync(path.join(__dirname,'..','app','src','main','assets','viewer_files.js'),'utf8');
const ok=(c,t)=>{n++;if(!c){console.error('FAIL '+t);process.exit(1);}};
/* One picture in a page; only what the script asks for. */
function largest(set,more){
  const at=Object.assign({src:'https://site.example/small.jpg',srcset:set},more||{});
  const img={tagName:'IMG',src:at.src,currentSrc:at.src,naturalWidth:400,naturalHeight:300,clientWidth:400,clientHeight:300,alt:'',getAttribute:k=>k in at?at[k]:null,closest:()=>null,getBoundingClientRect:()=>({width:400,height:300,top:0,left:0}),querySelectorAll:()=>[]};
  const document={title:'t',images:[img],querySelectorAll:s=>/img/.test(s)?[img]:[],querySelector:()=>null,body:{innerText:''}};
  const box={document,location:{href:'https://site.example/page'},URL,JSON,innerWidth:400,innerHeight:800,window:{},getComputedStyle:()=>({}),performance:{getEntriesByType:()=>[]}};
  const run=vm.runInNewContext(code,box);const got=run('best',at.src);return typeof got==='string'?got:JSON.stringify(got);
}
const cases=[
  ['https://a.example/x.jpg 400w, https://a.example/y.jpg 1200w','https://a.example/y.jpg'],
  ['https://substackcdn.example/image/fetch/w_424,c_limit,f_auto,q_auto:good/https%3A%2F%2Fb.example%2Fp.png 424w, https://substackcdn.example/image/fetch/w_1456,c_limit,f_auto,q_auto:good/https%3A%2F%2Fb.example%2Fp.png 1456w','https://substackcdn.example/image/fetch/w_1456,c_limit,f_auto,q_auto:good/https%3A%2F%2Fb.example%2Fp.png'],
  ['https://static.wix.example/m/a.jpg/v1/fill/w_600,h_400,al_c,q_80/a.jpg 1x,https://static.wix.example/m/a.jpg/v1/fill/w_1200,h_800,al_c,q_80/a.jpg 2x','https://static.wix.example/m/a.jpg/v1/fill/w_1200,h_800,al_c,q_80/a.jpg'],
  ['https://res.cloud.example/300x,200x/a.jpg 300w,https://res.cloud.example/900x,600x/a.jpg 900w','https://res.cloud.example/900x,600x/a.jpg'],
  ['/rel/one.jpg, /rel/two.jpg 2x','https://site.example/rel/two.jpg'],
  ['\n  /a.jpg   1.5x ,\n  /b.jpg   3x\n','https://site.example/b.jpg'],
  ['data:image/gif;base64,R0lGODlhAQABAAAAACw= 1000w, /real.jpg 900w','https://site.example/real.jpg'],
  ['/wide.jpg 700w, /tall.jpg 800w 1200h','https://site.example/tall.jpg'],
  [', ,, ','https://site.example/small.jpg'],
];
for(const [set,want] of cases){const got=largest(set);ok(got.includes(JSON.stringify(want)),set.slice(0,60)+' -> '+got);}
const t=Date.now();largest('a'+','.repeat(200000)+' '.repeat(200000));largest('a'+','.repeat(200000)+'b, c'+' '.repeat(200000)+'d');ok(Date.now()-t<3000,'broken lists of 400,000 characters do not stop the page');
if(process.argv[2])fs.writeFileSync(process.argv[2],JSON.stringify(cases));
console.log('PASS viewer files '+n+' checks');
