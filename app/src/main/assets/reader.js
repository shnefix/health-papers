/* Turns the words found on a photo into medical results. Pure code: no network, no storage. */
(function(root){
const T=(alias,unit,min,max)=>({a:alias.split("|"),u:unit,min,max});
// aliases (without accents), unit families, and the widest believable value (used only to reject misreadings)
const TESTS={
rbc:T("HEMATIES|GLOBULES ROUGES","mill",1,8),hb:T("HEMOGLOBINE","g",3,22),hct:T("HEMATOCRITE","%",10,65),
mcv:T("VGM","fl",50,130),mchc:T("CCMH","g",20,40),mch:T("TCMH","pg",15,45),rdw:T("IDC|IDR","%",8,35),
wbc:T("LEUCOCYTES|GLOBULES BLANCS","mm3",300,200000),neut:T("POLYNUCLEAIRES NEUTROPHILES|NEUTROPHILES","mm3",0,100000),
eos:T("POLYNUCLEAIRES EOSINOPHILES|EOSINOPHILES","mm3",0,20000),baso:T("POLYNUCLEAIRES BASOPHILES|BASOPHILES","mm3",0,5000),
lymph:T("LYMPHOCYTES","mm3",0,100000),mono:T("MONOCYTES","mm3",0,20000),plt:T("PLAQUETTES|NUMERATION DES PLAQUETTES","mm3",5,2000000),
retic:T("RETICULOCYTES","%",0,30),ferritin:T("FERRITINE|FERRITINEMIE","ng",1,20000),
crp:T("CRP|C REACTIVE PROTEINE|PROTEINE C REACTIVE|C-REACTIVE PROTEIN","mg",0,700),
esr:T("1 ERE HEURE|1ERE HEURE|PREMIERE HEURE|VITESSE DE SEDIMENTATION","mm",0,150),
ddimer:T("D DIMERES|D-DIMERES|DDIMERES","ng",10,100000),pt:T("TAUX DE PROTHROMBINE|TP","%",5,130),inr:T("INR","",0.5,15),
aptt:T("TCK PATIENT|TCA PATIENT|TEMPS DE CEPHALINE","s",10,200),aptt_ratio:T("RAPPORT PATIENT TEMOIN|RAPPORT TCK|RAPPORT","",0.4,8),
creat:T("CREATININE|CREATININEMIE","mg",2,150),egfr:T("CLAIRANCE MDRD|CLAIRANCE DE LA CREATININE|MDRD|DFG|CLAIRANCE","mlmin",2,200),
urea:T("UREE","g",0.05,5),uric:T("ACIDE URIQUE|URICEMIE","mg",5,200),
na:T("SODIUM|NATREMIE","mmol",95,185),k:T("POTASSIUM|KALIEMIE","mmol",1.5,9),cl:T("CHLORURES|CHLORE","mmol",60,140),
hco3:T("RESERVE ALCALINE|BICARBONATES|BICARBONATE","mmol",3,50),ca:T("CALCEMIE|CALCIUM","mg",40,180),prot:T("PROTIDES TOTAUX|PROTEINES TOTALES|PROTIDES","g",25,130),
glu:T("GLYCEMIE A JEUN|GLYCEMIE","g",0.15,12),hba1c:T("HEMOGLOBINE GLYQUEE|HEMOGLOBINE GLYCOSYLEE|GLYCOSYLEE|GLYQUEE|HBA1C|HEMOGLOBINE A1C","%",3,20),
eag:T("GLYCEMIE MOYENNE ESTIMEE|GLYCEMIE MOYENNE","g",0.4,6),
ast:T("ASAT|SGOT|TRANSAMINASES SGOT|ASAT SGOT|TRANSAMINASES ASAT","u",1,10000),alt:T("ALAT|SGPT|TRANSAMINASES SGPT|ALAT SGPT","u",1,10000),
alp:T("PHOSPHATASES ALCALINES","u",5,5000),ggt:T("GAMMA GT|GGT|GAMMA GLUTAMYL TRANSFERASE","u",1,5000),lipase:T("LIPASEMIE|LIPASE","u",1,20000),
chol:T("CHOLESTEROL TOTAL|CHOLESTEROL","g",0.3,8),hdl:T("HDL CHOLESTEROL|CHOLESTEROL HDL|HDL","g",0.05,3),nonhdl:T("CHOLESTEROL NON HDL|NON HDL CHOLESTEROL","g",0.1,7),
ldl:T("LDL CHOLESTEROL|CHOLESTEROL LDL|LDL","g",0.05,6),tg:T("TRIGLYCERIDES","g",0.1,30),
bnp:T("NT PROBNP|PRO BNP|NTPROBNP|BNP","pg",1,100000),tropo:T("TROPONINE I HYPERSENSIBLE|TROPONINE I|TROPONINE HYPERSENSIBLE|TROPONINE","pg",0,100000),
tsh:T("TSH ULTRASENSIBLE|TSH US|TSH","ui",0.001,200),ft4:T("FT4|T4 LIBRE|T4L","pmol",1,100)};
TESTS._t={a:["TEMPS TEMOIN","TEMPS DU TEMOIN","TEMPS DU TEMOIN TCK"],u:"s",min:5,max:200};TESTS._p={a:["TEMPS PATIENT","TEMPS DU PATIENT"],u:"s",min:5,max:250};
const NORANGE=["hba1c","eag","inr","nonhdl"];
const CELLS=["neut","eos","baso","lymph","mono"],BLOOD=["rbc","hb","hct","mcv","mchc","mch","rdw","wbc","plt",...CELLS];
const ANTI=["Amoxicilline","Amoxicilline + ac. clavulanique","Ticarcilline","Céfalotine","Céfixime","Céfotaxime","Ceftazidime","Céfoxitine","Imipénème","Gentamicine","Amikacine","Tobramycine","Kanamycine","Ciprofloxacine","Ofloxacine","Tétracycline","Chloramphénicol","Fosfomycine","Triméthoprime + SXT","Colistine","Nitrofurantoïne","Ertapénème","Ceftriaxone","Acide nalidixique"];
const ANTIKEY={"Amoxicilline + ac. clavulanique":["AMX ACIDE CLAVULANIQUE","AMX ACIDE","AMOXICILLINE ACIDE CLAVULANIQUE"],"Triméthoprime + SXT":["TRIMETHOPRIME SXT","TRIMETHOPRIME"],"Chloramphénicol":["CHLORANPHENICOL","CHLORAMPHENICOL"]};
const GERMS=["Escherichia coli","Klebsiella pneumoniae","Klebsiella oxytoca","Proteus mirabilis","Pseudomonas aeruginosa","Enterococcus faecalis","Staphylococcus aureus","Staphylococcus saprophyticus","Enterobacter cloacae","Citrobacter freundii","Candida albicans","Acinetobacter baumannii","Serratia marcescens","Morganella morganii"];
const plain=s=>s.normalize("NFD").replace(/[\u0300-\u036f]/g,"").toUpperCase();
const key=s=>plain(s).replace(/[.\u2022\u00b7:_*]/g,"").replace(/[^A-Z0-9]+/g," ").trim();
const lev=(a,b)=>{if(Math.abs(a.length-b.length)>4)return 9;let p=[...Array(b.length+1).keys()];for(let i=1;i<=a.length;i++){const q=[i];for(let j=1;j<=b.length;j++)q[j]=Math.min(q[j-1]+1,p[j]+1,p[j-1]+(a[i-1]!==b[j-1]));p=q}return p[b.length]};
const alike=(s,a)=>{const x=s.replace(/ /g,""),y=a.replace(/ /g,"");if(x===y)return 1;if(y.length<=4)return 0;const d=lev(x,y),r=1-d/y.length;return r>=(y.length<=6?.82:.76)?r:0};
const digits=s=>s.replace(/[OoQØ]/g,"0").replace(/[lI|!]/g,"1").replace(/[Ss]/g,"5").replace(/B/g,"8");
const numTok=s=>{const t=digits(s.replace(/[*'\u2019\u2022\u00b0]+$/,"").replace(/^[.\u2022\u00b7…]{2,}/,""));const letters=(s.match(/[A-Za-z]/g)||[]).length,ds=(s.match(/[0-9]/g)||[]).length;if(!/^\.?\d[\d.,]*$/.test(t)||letters>Math.max(ds,/^[O]{3}$/i.test(s)?3:0))return null;return t.replace(/,/g,".").replace(/\.$/,"")};
const unitOf=s=>{const u=plain(s).replace(/[0O]\b/g,"O").replace(/\s/g,"");
 if(/MILL|^I?[1I][O0].?[6'].?\/?MM|IO'\/MM|106\/|10\^?6/.test(u))return"mill";if(/^(103|IO3|10\^?3)/.test(u))return"mm3k";
 if(/[\/I1L]MM[3S]?|^MM3/.test(u))return"mm3";if(/^[\/I1L]M[L1I]|^\/ML/.test(u))return"perml";if(/MIN/.test(u))return"mlmin";
 if(/^M?MO|MMO|RNMD|RNRD|MRND|MMD/.test(u))return"mmol";if(/^PMO/.test(u))return"pmol";if(/^.{0,2}(MOL|NOL)/.test(u))return"umol";if(/^[UPM]?UI\/ML|^[\u00b5\u03bcU]UI|MUI\/L/.test(u))return"ui";
 if(/^NG/.test(u))return"ng";if(/^PG\/M|^PG\/|^PGM/.test(u))return"pg";if(/^PG|^P9/.test(u))return"pg";if(/^MG/.test(u))return"mg";if(/^FL|^FT$|^FI$|^F1$/.test(u))return"fl";
 if(/^U[I1L]?\/|^[UI]+\/L|^UL?$|^U1/.test(u))return"u";if(/%/.test(u))return"%";if(/^G/.test(u))return"g";if(/^S$|^SEC/.test(u))return"s";if(/^MM$/.test(u))return"mm";return null};

function lines(ws){ // neighbours to the right of each word
 return ws.map((a,i)=>{let b=null,bd=1e9;ws.forEach((c,j)=>{if(i===j)return;const gap=c.x-(a.x+a.w),dy=Math.abs(c.cy-a.cy),h=Math.max(a.h,c.h);if(gap>-h*.4&&gap<h*1.6&&dy<h*.62){const d=gap+dy;if(d<bd){bd=d;b=j}}});return b})}

function read(raw,opt={}){
 const ws=raw.filter(w=>String(w[0]).trim()).map(w=>({t:String(w[0]).trim(),x:w[1],y:w[2],w:w[3],h:w[4],cx:w[1]+w[3]/2,cy:w[2]+w[4]/2}));
 const out={date:null,time:null,items:[],culture:null,lab:null,labels:0,others:[]};if(!ws.length)return out;
 const hs=ws.map(w=>w.h).sort((a,b)=>a-b),H=hs[hs.length>>1]||20,W=Math.max(...ws.map(w=>w.x+w.w)),next=lines(ws);
 const all=key(ws.map(w=>w.t).join(" "));
 if(/RAMZI|NABEUL/.test(all)&&/ZOUA|LABO/.test(all))out.lab="Laboratoire Mohamed Ramzi Zouaoui, Nabeul";else if(/KHEMAIS|KELIB|IDEAL CONCEPTION|BELHAOUANE/.test(all))out.lab="Laboratoire Khemais Zouaoui, Kelibia";
 // date
 const now=opt.today||new Date().toISOString().slice(0,10),ds=[];
 ws.forEach((w,i)=>{const s=digits(w.t.replace(/[^0-9OoIlSBQ|\/.\-]/g,""));const m=s.match(/^(\d\d)[\/1.\-7]?(\d\d)[\/1.\-7]?(20\d\d)$/);if(!m)return;let[,d,mo,y]=m;if(+mo<1||+mo>12||+d<1||+d>31)return;const iso=`${y}-${mo}-${d}`;if(iso>now)return;
  const n=ws.filter(q=>q.x>w.x+w.w-6&&q.x<w.x+w.w+H*5&&Math.abs(q.cy-w.cy)<H*2).map(q=>digits(q.t).match(/^([01]\d|2[0-3])[:.]?([0-5]\d)$/)).find(Boolean);
  const before=key(ws.filter(q=>q.x<w.x&&q.x>w.x-H*9&&Math.abs(q.cy-w.cy)<H*1.8).map(q=>q.t).join(" "));
  ds.push({iso,time:n?n[1]+":"+n[2]:null,s:(n?3:0)+(/PVT|DU|FAIT/.test(before)?2:0)+(/NAISS|NE E/.test(before)?-9:0)})});
 ds.sort((a,b)=>b.s-a.s||b.iso.localeCompare(a.iso));if(ds[0]&&ds[0].s>-5){out.date=ds[0].iso;out.time=ds[0].time}

 // names of tests
 const labels=[];ws.forEach((w,i)=>{let j=i,s="",n=0;while(j!=null&&n<5){s=(s+" "+ws[j].t.replace(/[.\u2022\u00b7…:]{2,}.*$/,"")).trim();n++;const k=key(s);if(k.length>2)for(const c in TESTS)for(const a of TESTS[c].a){const r=alike(k,a);if(r)labels.push({c,r:r+a.length*.01,len:a.length,x:w.x,y0:w.cy,y:ws[j].cy,xe:ws[j].x+ws[j].w,i,j})}if(/[.\u2022…]{3,}/.test(ws[j].t))break;j=next[j]}});
 labels.sort((a,b)=>b.r-a.r||b.len-a.len);let L=[];const usedW=new Set();for(const l of labels){const span=[];let q=l.i;while(q!=null){span.push(q);if(q===l.j)break;q=next[q]}if(span.some(q=>usedW.has(q)))continue;span.forEach(q=>usedW.add(q));L.push(l)}
 const urine=/URINE|CYTOBACT|BACTERIOLOG/.test(all)&&!/HEMATOLOGIE|HEMOGRAMME/.test(all);if(urine)L=L.filter(l=>!BLOOD.includes(l.c));
 if(/CEPHALINE|TCK|TCA/.test(all)&&!L.some(l=>l.c==="aptt"&&!/CEPHALINE/.test(key(ws[l.i].t+" "+ws[l.j].t))))L=L.filter(l=>l.c!=="aptt").map(l=>l.c==="_p"?{...l,c:"aptt"}:l);
 const lx=L.map(l=>l.x).sort((a,b)=>a-b)[L.length>>1]||0;L=L.filter(l=>l.x<W*.42);

 // numbers with their unit
 const N=[],eaten=new Set();ws.slice().sort((a,b)=>a.x-b.x).forEach(w=>{const i=ws.indexOf(w);if(eaten.has(i))return;let t=w.t,u=null,op="";
  let m=t.match(/^([<>])(.+)$/);if(m){op=m[1];t=m[2]}m=t.match(/^([\d.,OlI]+)([%a-zA-Z\/].*)$/);if(/^(10|IO|1O|lO)[36'\u00b3\u2076]?.{0,2}\/?mm/i.test(t))return;if(m&&/^mm/i.test(m[2])&&/[Il1]$/.test(m[1]))m[1]=m[1].slice(0,-1);let v=numTok(t);if(v==null&&/^[Oo]$/.test(t)&&next[i]!=null&&unitOf(ws[next[i]].t)==="mm3")v="0";if(v==null&&m){v=numTok(m[1]);u=unitOf(m[2])}if(v==null&&/^\d+0\/0$/.test(t)){v=t.slice(0,-3);u="%"}if(v==null)return;
  let e=w,j=next[i];while(j!=null&&/^\d{1,3}$/.test(v)&&/^[\dOoIl]{3}$/.test(ws[j].t)&&ws[j].x-(e.x+e.w)<H*.75&&ws[j].h<w.h*1.7){v+=digits(ws[j].t);eaten.add(j);e=ws[j];j=next[j]}
  const near=ws.filter((q,n)=>q!==e&&q!==w&&q.x>=e.x+e.w-H*.4&&q.x<e.x+e.w+H*2.2&&Math.abs(q.cy-e.cy)<H*.95).sort((a,b)=>a.x-b.x);
  if(!u)for(const q of near){u=unitOf(q.t);if(u)break;if(numTok(q.t)!=null)break}
  N.push({v:parseFloat(v),s:v,u,op,x:w.x,xe:e.x+e.w,y:w.cy,h:w.h,w0:w,soit:ws.some(q=>/^SOIT/i.test(plain(q.t))&&q.x<w.x&&w.x-(q.x+q.w)<H*5&&Math.abs(q.cy-w.cy)<H*1.1)})});
 const hdr=ws.find(w=>/^ANTE(RI|CE)/.test(plain(w.t))&&w.x>W*.45),limit=hdr?hdr.x-W*.045:W*.62;
 let V=N.filter(n=>n.soit?true:n.x>W*.3&&n.x<limit);
 const fam=(c,n)=>{const t=TESTS[c];if(CELLS.includes(c)){return n.u==="mm3"?2:n.u==="%"?-3:n.u===null?.2:-2}if(n.soit)return-3;if(c==="plt"&&n.u==="mm3k")return 2;if(c==="plt"&&n.u==="mill"&&n.v<2000)return 1.2;if(!n.u)return t.u?.55:1.2;if(n.u===t.u)return 2;const near={g:["mg","u"],mg:["g","ng"],u:["g"],pg:["fl"],fl:["pg","%"],ng:["mg"],mill:["mm3k","mm3"],mm3:["perml"],"":["%"],mlmin:["perml","mm3"],pmol:["mmol"],ui:["u"]};return(near[t.u]||[]).includes(n.u)?.7:-1.5};
 const okv=(c,n)=>n.v>=TESTS[c].min&&n.v<=TESTS[c].max;
 const fit=(A,B,score,tol)=>{let best={s:-1,a:0,b:0};for(let b=-.09;b<=.0901;b+=.01)for(let a=-150;a<=150;a+=5){let s=0;for(const l of A){let m=0;for(const n of B){const d=Math.abs(n.y-(l.y+a+b*(l.y-1200)));if(d<tol){const q=score(l,n);if(q>0)m=Math.max(m,q*(1-d/tol*.7))}}s+=m}s-=(Math.abs(a)*.0025+Math.abs(b)*2);if(s>best.s)best={s,a,b}}return best};
 const S=(l,n)=>okv(l.c,n)&&n.x>l.xe-H?fam(l.c,n):-1;
 const tol=H*1.25,got=[];
 const take=(A,B)=>{if(!A.length||!B.length)return;const f=fit(A,B,S,tol),P=[];for(const l of A)for(const n of B){const d=Math.abs(n.y-(l.y+f.a+f.b*(l.y-1200))),q=S(l,n);if(d<tol&&q>0)P.push({l,n,q:q*(1-d/tol*.7)})}P.sort((a,b)=>b.q-a.q);const ul=new Set(),un=new Set();for(const p of P)if(!ul.has(p.l)&&!un.has(p.n)){ul.add(p.l);un.add(p.n);got.push(p)}};
 // first pass finds the column where the results are printed; the second reads only that column
 take(L,V.filter(n=>!n.soit));const cx=got.map(p=>p.n.x).sort((a,b)=>a-b)[got.length>>1];got.length=0;
 const inCol=n=>cx==null||(n.x>cx-W*.095&&n.x<cx+W*.055),main=V.filter(n=>!n.soit&&inCol(n)),soit=V.filter(n=>n.soit);
 const useSoit=soit.some(n=>n.u==="mm3");take(L.filter(l=>!(useSoit&&CELLS.includes(l.c))),main);if(useSoit)take(L.filter(l=>CELLS.includes(l.c)),soit);

 // normal ranges, right side of the paper
 const R=[],rx=cx==null?W*.6:Math.max(cx+W*.17,W*.5),right=ws.filter(w=>w.x>rx);const joined=right.map(w=>{let s=w.t,e=w,n=0,j=next[ws.indexOf(w)];const parts=[w];while(j!=null&&n<4&&!/\)/.test(s)){s+=" "+ws[j].t;e=ws[j];parts.push(e);j=next[j];n++}return{s,w,e}});
 for(const q of joined){let m=q.s.match(/^\(?\s*([\d.,OlI]+)\s*[-\u2013~]\s*([\d.,OlI]+)/);const mm=/M?MO[LNT1I]|MMO|RNMO/.test(plain(q.s))||right.some(z=>z.x>q.e.x&&z.x-q.e.x-q.e.w<H*2&&Math.abs(z.cy-q.e.cy)<H&&/MMO|RNMO|MOTN|PMO/.test(plain(z.t)));if(m){const lo=parseFloat(numTok(m[1])),hi=parseFloat(numTok(m[2]));if(hi>lo)R.push({low:lo,high:hi,y:(q.w.cy+q.e.cy)/2,x:q.w.x,mm})}else if((m=q.s.match(/^[<\u2039]\s*([\d.,OlI]+)/))){const hi=parseFloat(numTok(m[1]));if(hi>0)R.push({low:null,high:hi,y:q.w.cy,x:q.w.x})}}
 const rn=N.filter(n=>n.x>rx&&!n.op&&!n.soit&&n.x>(hdr?hdr.x+H*3:0));for(const a of rn)for(const b of rn)if(b.x>a.xe+H*1.5&&b.x-a.xe<W*.24&&Math.abs(a.y-b.y)<H*1.05&&b.v>a.v)R.push({low:a.v,high:b.v,y:(a.y+b.y)/2,x:a.x,scale:1});
 const D=opt.ranges||{},good=(c,r)=>{if(NORANGE.includes(c)||c[0]==="_"||(r.mm&&TESTS[c].u!=="mmol"&&TESTS[c].u!=="pmol"))return 0;const d=D[c];if(!d)return r.high<=TESTS[c].max*1.05&&(r.low==null||r.low>=TESTS[c].min*.3)?1:0;const nr=(p,q)=>p==null&&q==null?1:p==null||q==null?0:q===0?(p===0?1:0):p/q>.62&&p/q<1.6;return nr(r.high,d.high)&&nr(r.low,d.low)?1.5:0};
 const gv=got.map(p=>({c:p.l.c,y:p.n.y,p})),rf=R.length?fit(gv,R,(g,r)=>good(g.c,r),H*1.3):null,ur=new Set();
 for(const g of gv.sort((a,b)=>a.y-b.y)){const{l,n,q}=g.p,o={code:l.c,value:n.v,op:n.op,low:null,high:null,rangeFrom:null,sure:q>1.15&&!(n.s[0]==="."),box:[n.x,n.w0.y,n.xe-n.x,n.w0.h],lbox:[l.x,l.y]};
  if(o.code==="plt"&&o.value<3000)o.value*=1000;
  if(rf){let b=null,bd=H*1.3;for(const r of R){const d=Math.abs(r.y-(g.y+rf.a+rf.b*(g.y-1200)))+(r.scale?0:-2);if(d<bd&&good(g.c,r)&&!ur.has(r)){bd=d;b=r}}if(b){ur.add(b);o.low=b.low;o.high=b.high;o.rangeFrom="paper";if(o.code==="plt"&&o.high<3000){o.low*=1000;o.high*=1000}}}
  if(o.code[0]==="_")continue;if(o.rangeFrom!=="paper"&&D[o.code]){o.low=D[o.code].low;o.high=D[o.code].high;o.rangeFrom="before"}
  if(!out.items.some(z=>z.code===o.code))out.items.push(o)}
 for(const l of L)if(l.c[0]!=="_"&&!out.items.some(z=>z.code===l.c)&&!(l.c==="wbc"&&/FORMULE/.test(plain(ws[l.i].t)))){const d=D[l.c]||{};out.items.push({code:l.c,value:null,op:"",low:d.low??null,high:d.high??null,rangeFrom:"before",sure:false,box:null,lbox:[l.x,l.y]})}
 // numbers in the results column whose name could not be read: the person chooses the test
 const used=new Set(got.map(p=>p.n));out.others=main.filter(n=>!used.has(n)&&n.u&&n.u!=="umol"&&L.length>1&&n.y>Math.min(...L.map(l=>l.y))-H*4&&!(n.u==="mmol"&&got.some(p=>p.n.u!=="mmol"&&n.y>p.n.y&&n.y-p.n.y<H*2.2))).map(n=>({value:n.v,u:n.u,box:[n.x,n.w0.y,n.xe-n.x,n.w0.h],codes:Object.keys(TESTS).filter(c=>c[0]!=="_"&&TESTS[c].u===n.u&&okv(c,n)&&!out.items.some(i=>i.code===c))}));
 out.labels=L.length;out.items.sort((a,b)=>(a.lbox[1])-(b.lbox[1]));

 // germ and antibiotics
 const AL=[];ws.forEach((w,i)=>{let j=i,s="",n=0;while(j!=null&&n<4){s=(s+" "+ws[j].t).trim();n++;const k=key(s);for(const a of ANTI)for(const q of ANTIKEY[a]||[key(a)]){const r=alike(k,q);if(r)AL.push({a,r,len:q.length,y:ws[i].cy,x:w.x,i})}j=next[j]}});
 AL.sort((a,b)=>b.r+b.len*.004-a.r-a.len*.004);const al=[];for(const z of AL)if(!al.some(q=>q.i===z.i||q.a===z.a))al.push(z);
 if(al.length>=4){const mx=al.map(z=>z.x).sort((a,b)=>a-b)[al.length>>1],A=al.filter(z=>Math.abs(z.x-mx)<W*.12);
  const res=[];ws.forEach(w=>{const k=key(w.t);if(w.x<mx+W*.2)return;if(alike(k,"SENSIBLE")||/^S[A-Z]{1,3}[S5]?[IL1]?B[IL1]/.test(k)||lev(k.replace(/ /g,""),"SENSIBLE")<=3)res.push({r:"S",y:w.cy,x:w.x});else if(alike(k,"RESISTANT")||lev(k.replace(/ /g,""),"RESISTANT")<=3)res.push({r:"R",y:w.cy,x:w.x});else if(alike(k,"INTERMEDIAIRE"))res.push({r:"I",y:w.cy,x:w.x})});
  const f=fit(A,res,()=>1,H*1.6),sus={},P=[];for(const z of A)for(const r of res){const d=Math.abs(r.y-(z.y+f.a+f.b*(z.y-1200)));if(d<H*1.6)P.push({z,r,d})}P.sort((a,b)=>a.d-b.d);const uz=new Set(),ux=new Set();for(const p of P)if(!uz.has(p.z)&&!ux.has(p.r)){uz.add(p.z);ux.add(p.r);sus[p.z.a]=p.r.r}for(const z of A)sus[z.a]??="";
  out.culture={germ:null,esbl:/BLSE|SPECTRE ELARGI|SPECTRE ETENDU/.test(all),susceptibility:Object.fromEntries(ANTI.filter(a=>a in sus).map(a=>[a,sus[a]]))}}
 for(const g of GERMS){const[a,b]=g.toUpperCase().split(" ");const i=ws.findIndex((w,i)=>alike(key(w.t),a)&&ws.some(q=>q.x>w.x&&q.x-w.x-w.w<H*2.5&&Math.abs(q.cy-w.cy)<H*2.2&&(key(q.t)===b||alike(key(q.t),b))));if(i>=0){out.culture??={germ:null,esbl:/BLSE|SPECTRE ELARGI|SPECTRE ETENDU/.test(all),susceptibility:{}};out.culture.germ=g;break}}
 return out}
const api={read,TESTS,ANTI,GERMS,plain};if(typeof module!=="undefined")module.exports=api;else root.Reader=api;
})(this);
