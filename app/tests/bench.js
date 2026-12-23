// Test bench: serves the app's real screens to a browser on this computer, with a real SQLite database.
// The phone parts (camera, reader, printer) are replaced by stand-ins. node bench.js <work folder>
const http=require("http"),fs=require("fs"),path=require("path"),{DatabaseSync}=require("node:sqlite"),{execFileSync}=require("child_process");
const W=process.argv[2],A=path.join(__dirname,"../src/main/assets"),PH=path.join(W,"photos"),DB=path.join(W,"records.db"),BX=path.join(__dirname,"../../release/family/boxes");let db;
const open=()=>{db=new DatabaseSync(DB);db.exec("PRAGMA foreign_keys=ON")};
const reset=full=>{db?.close();fs.rmSync(DB,{force:true});fs.mkdirSync(PH,{recursive:true});if(full){execFileSync("tar",["-xf",path.join(__dirname,"../../release/jamila-records.zip"),"-C",W],{env:{...process.env,PATH:"C:\\Windows\\System32"}});open()}else{open();db.exec(fs.readFileSync(path.join(A,"schema.sql"),"utf8"))}};
reset(process.argv[3]==="full");
const shim=`<script>window.LOG=[];const _x=(p,b)=>{const r=new XMLHttpRequest;r.open("POST","/native/"+p,false);r.send(JSON.stringify(b));return r.responseText};
window.NEXT=[];window.OFFER={};window.Native={info:()=>JSON.stringify({lang:"en",dark:false,version:"1.4"}),checkUpdate:i=>setTimeout(()=>App.done(i,OFFER),300),getUpdate:()=>LOG.push("getUpdate"),stopUpdate:()=>LOG.push("stopUpdate"),query:(s,a)=>_x("query",[s,a]),batch:j=>_x("batch",j),photo:(n,w)=>_x("photo",[n,w]),deletePhoto:n=>_x("delete",n),boxes:()=>_x("boxes",0),addBox:n=>_x("addbox",n)==="1",
camera:()=>setTimeout(()=>App.photos(NEXT.splice(0,1)),50),pick:()=>setTimeout(()=>App.photos(NEXT.splice(0)),50),read:(n,d,i)=>setTimeout(()=>App.done(i,JSON.parse(_x("read",[n,d]))),30),rotate:(n,d,i)=>{LOG.push("rotate "+d);setTimeout(()=>App.done(i,true),10)},
print:t=>LOG.push("print "+t),export:n=>LOG.push("export "+n),share:(n,b)=>{LOG.push("share "+n+" "+b.length);_x("pdf",b)},restore:()=>{_x("reset",1);App.restored(true)},bars:d=>LOG.push("bars "+d)};window.alert=m=>LOG.push("alert "+m);window.confirm=m=>{LOG.push("confirm "+m);return true}<\/script>`;
const type={".js":"text/javascript",".css":"text/css",".html":"text/html"};
http.createServer((q,r)=>{let b="";q.on("data",d=>b+=d);q.on("end",()=>{try{const u=q.url.split("?")[0];
 if(u.startsWith("/native/")){const f=u.slice(8),a=b?JSON.parse(b):null;let o="{}";
  if(f==="query"){try{o=JSON.stringify(db.prepare(a[0]).all(...JSON.parse(a[1])))}catch(e){o=JSON.stringify({error:e.message})}}
  if(f==="batch"){let p=0;db.exec("BEGIN");try{for(const[s,v,k]of JSON.parse(a)){const i=db.prepare(s).run(...v.map(x=>x==="$id"?p:x));if(k)p=Number(i.lastInsertRowid)}db.exec("COMMIT")}catch(e){db.exec("ROLLBACK");o=JSON.stringify({error:e.message})}}
  if(f==="photo")o=fs.existsSync(path.join(PH,a[0]))?"data:image/jpeg;base64,"+fs.readFileSync(path.join(PH,a[0])).toString("base64"):"";
  if(f==="read"){const n=a[0].replace(/^T/,"").replace(".jpg",""),w=JSON.parse(fs.readFileSync(path.join(W,"words",n+".json"),"utf8").replace(/^\uFEFF/,"")).w,m=require("fs").readFileSync(path.join(PH,a[0]));let i=2,wd=0,ht=0;while(i<m.length){const l=m.readUInt16BE(i+2);if(m[i+1]>=0xC0&&m[i+1]<=0xC2){ht=m.readUInt16BE(i+5);wd=m.readUInt16BE(i+7);break}i+=2+l}const k=Math.max(wd,ht)/2400;o=JSON.stringify({w:wd,h:ht,words:w.map(z=>[z[0],...z.slice(1).map(v=>Math.round(v*k))])})}
  if(f==="boxes"&&fs.existsSync(path.join(BX,"boxes.json")))o=fs.readFileSync(path.join(BX,"boxes.json"),"utf8");if(f==="addbox"){const n=path.basename(a);o="0";if(fs.existsSync(path.join(BX,n))){fs.copyFileSync(path.join(BX,n),path.join(PH,n));o="1"}}
  if(f==="delete")fs.rmSync(path.join(PH,path.basename(a)),{force:true});if(f==="reset")reset(a);if(f==="pdf")fs.writeFileSync(path.join(W,"doctor.pdf"),Buffer.from(a,"base64"));if(f==="save")fs.writeFileSync(path.join(W,"sheet.html"),a);if(f==="copy")fs.copyFileSync(path.join(PH,path.basename(a)),path.join(PH,"T"+path.basename(a)));
  r.end(o);return}
 const p=path.join(A,u==="/"?"index.html":path.basename(u));let t=fs.readFileSync(p);if(u==="/")t=t.toString().replace('<script src="reader.js">',shim+'<script src="reader.js">');r.setHeader("content-type",type[path.extname(p)]+";charset=utf-8");r.setHeader("cache-control","no-store");r.end(t)}catch(e){r.statusCode=500;r.end(String(e))}})}).listen(8123,"127.0.0.1",()=>console.log("bench ready on 8123"));
