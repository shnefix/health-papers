// Scores reader.js on the real photos against the results that were typed and checked by hand.
const fs=require("fs"),path=require("path"),R=require("../src/main/assets/reader.js");
const dir=process.argv[2],verbose=process.argv[3]==="-v",D=JSON.parse(fs.readFileSync(path.join(__dirname,"../../data/medical-records.json"),"utf8"));
let ok=0,wrong=0,blank=0,miss=0,extra=0,rok=0,rbad=0,rbefore=0,dOk=0,dBad=0,sureWrong=0,cOk=0,cBad=0,cMiss=0,unn=0;
const docOf={};for(const d of D.documents)for(const p of d.photos)docOf[p]??=d;
for(const f of fs.readdirSync(dir).filter(f=>f.endsWith(".json"))){
 const name=f.replace(".json",".jpg"),w=JSON.parse(fs.readFileSync(path.join(dir,f),"utf8").replace(/^\uFEFF/,"")).w,doc=docOf[name],exp=D.results.filter(r=>r.photo===name&&!r.quoted);
 // ranges known only from OTHER papers, as on the phone
 const ranges={};for(const r of D.results)if(doc&&r.doc!==doc.id&&!r.quoted&&(r.low!=null||r.high!=null))ranges[r.code]={low:r.low,high:r.high};
 const o=R.read(w,{ranges,today:"2026-12-22"}),log=[];
 if(doc&&exp.length){if(o.date===doc.date)dOk++;else{dBad++;log.push(`date ${o.date} not ${doc.date}`)}}
 const docRes=doc?D.results.filter(r=>r.doc===doc.id&&!r.quoted):[];
 for(const e of exp){const g=o.items.find(i=>i.code===e.code);if(!g){const h=o.others.find(x=>Math.abs(x.value-e.value)<1e-6||x.value*1000===e.value);if(h){unn++;log.push(`unnamed ${e.code} ${e.value}`)}else{miss++;log.push(`miss ${e.code} ${e.value}`)}}else if(g.value==null){blank++;log.push(`blank ${e.code} ${e.value}`)}else if(Math.abs(g.value-e.value)<1e-6){ok++;if(g.rangeFrom==="paper"){if(g.low==e.low&&g.high==e.high)rok++;else{rbad++;log.push(`range ${e.code} ${g.low}-${g.high} not ${e.low}-${e.high}`)}}else rbefore++}else{wrong++;if(g.sure)sureWrong++;log.push(`WRONG${g.sure?"(sure)":""} ${e.code} ${g.value} not ${e.value}`)}}
 for(const g of o.items)if(g.value!=null&&!exp.some(e=>e.code===g.code)){const r=docRes.find(e=>e.code===g.code);if(r&&Math.abs(r.value-g.value)<1e-6)continue;extra++;log.push(`extra ${g.code} ${g.value}${g.sure?" (sure)":""}`)}
 for(const c of D.cultures)if(c.photos.includes(name)&&o.culture)for(const[a,v]of Object.entries(o.culture.susceptibility)){if(!v)cMiss++;else if(c.susceptibility[a]===v)cOk++;else{cBad++;log.push(`culture ${a} ${v} not ${c.susceptibility[a]}`)}}
 if(verbose&&(log.length||exp.length))console.log(name.slice(11,17),doc?doc.id:"-",`exp ${exp.length}`,o.culture?`[${o.culture.germ} esbl=${o.culture.esbl}]`:"",log.join("; "))}
const n=ok+wrong+blank+miss+unn;console.log(`values: ${ok}/${n} right, ${wrong} wrong (${sureWrong} not marked as doubtful), ${blank} left blank, ${unn} read but unnamed, ${miss} not found, ${extra} extra`);
console.log(`ranges: ${rok} right from the paper, ${rbad} wrong, ${rbefore} taken from an earlier paper | dates: ${dOk} right, ${dBad} not | antibiotics: ${cOk} right, ${cBad} wrong, ${cMiss} blank`);
