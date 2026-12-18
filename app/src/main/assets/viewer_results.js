(function(){
/* Update 41: the result links of a web search page, in page order. Reads the page, changes nothing.
   Known result markup first; if the page looks different, any outgoing link with a real title counts. */
var out=[],seen={},here=location.hostname.replace(/^www\./,'');
function unwrap(u){
  try{var q=new URL(u,location.href);
    /* only the search site's own redirect links are unwrapped; an ordinary result keeps its address */
    if(q.hostname.replace(/^www\./,'').split('.').slice(-2).join('.')!==here.split('.').slice(-2).join('.'))return q.href;
    var names=['uddg','u','url','q','target'];
    for(var i=0;i<names.length;i++){var v=q.searchParams.get(names[i]);if(v&&/^https:\/\//.test(v))return v;}
    return q.href;}catch(e){return ''}
}
function base(h){return h.split('.').slice(-2).join('.')}
function host(u){try{return new URL(u).hostname.replace(/^www\./,'')}catch(e){return ''}}
function add(a,snippet){
  var u=unwrap(a.getAttribute('href')||''),h=host(u),t=(a.innerText||'').replace(/\s+/g,' ').trim();
  if(u.indexOf('https://')!==0||!h||base(h)===base(here))return;   /* the search site's own links are not results */
  if(/(^|\.)(duckduckgo\.com|google\.[a-z.]+|bing\.com|microsoft\.com|startpage\.com)$/.test(h)&&/\/(y\.js|aclk|ck\/a|settings|privacy|about)/.test(u))return;
  var key=h+new URL(u).pathname;if(seen[key]||t.length<8||out.length>=10)return;seen[key]=1;
  out.push({u:u,t:t.slice(0,140),s:(snippet||'').replace(/\s+/g,' ').trim().slice(0,300)});
}
document.querySelectorAll('a.result__a').forEach(function(a){
  var box=a.closest('.result');if(box&&/result--ad/.test(box.className))return;
  var s=box?box.querySelector('.result__snippet'):null;add(a,s?s.innerText:'');
});
if(!out.length)document.querySelectorAll('li.b_algo h2 a, div.g a h3, h2 a.title, a.title, article h2 a, .result h2 a, .result h3 a').forEach(function(n){
  var a=n.tagName==='A'?n:n.closest('a');if(!a)return;var box=a.closest('li,article,.result,div.g');add(a,box?box.innerText.replace(a.innerText,''):'');
});
if(!out.length)document.querySelectorAll('main a[href], #links a[href], body a[href]').forEach(function(a){if((a.innerText||'').trim().length>=20)add(a,'');});
return JSON.stringify(out);
})()
