// Update 71: the names by which a page marks a download icon. Run: node host-tests/download_icon_test.js
const fs=require('fs'),path=require('path');
const src=fs.readFileSync(path.join(__dirname,'..','app','src','main','assets','viewer_files.js'),'utf8');
const m=src.match(/\/\*DLICON-START\*\/([\s\S]*?)\/\*DLICON-END\*\//);if(!m)throw new Error('DLICON not found');
const DLICON=new Function(m[1]+';return DLICON;')();let n=0;
const yes=['fa fa-download','fas fa-cloud-download-alt','bi bi-download','mdi mdi-download','glyphicon glyphicon-download-alt','icon-download','btn downloadBtn','material-icons file_download','material-icons get_app','material-symbols-outlined download','save_alt','#icon-download','/static/sprite.svg#download','download.svg','ic_file_download.png','fa-arrow-down-to-line','heroicon arrow-down-tray','bi-cloud-arrow-down','fa-circle-arrow-down','fa-arrow-alt-circle-down','Download video','video-download-button','lucide lucide-download','bi-box-arrow-in-down','fa-file-arrow-down','icon_download_24','js-downloads'];
const no=['','fa fa-thumbs-up','bookmark','share','fa-arrow-down','chevron-down','bi-arrow-down','dropdown-toggle','fa-caret-down','more_vert','fa-ellipsis-v','upload','fa-cloud-upload','load-more','countdown','slide-down','shutdown','icon-heart','breakdown','arrow-down-wide-short','sort-down','undownloaded'.replace('download','loaded')];
for(const s of yes){if(!DLICON(s))throw new Error('should be a download icon: '+s);n++;}
for(const s of no){if(DLICON(s))throw new Error('should not be a download icon: '+s);n++;}
if(!/var ICON=!V\.test\(p\)&&!A\.test\(p\)&&!I\.test\(p\)&&!a\.hasAttribute\('download'\)&&\(HASV\|\|HASA\)/.test(src))throw new Error('an icon link counts only on a page that plays media');n++;
if(!src.includes("else if(ICON||a.hasAttribute('download')||"))throw new Error('the icon triggers the same path as the word');n++;
new Function('document','location',src.replace(/^[\s\S]*?\(function\(\)\{/,'(function(){return;'));
console.log('PASS download icons',n,'checks');
