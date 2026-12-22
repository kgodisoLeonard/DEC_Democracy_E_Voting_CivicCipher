import http from "node:http";
import { readFile } from "node:fs/promises";
import { fileURLToPath } from "node:url";
import { join } from "node:path";
const root=fileURLToPath(new URL("../src/",import.meta.url));
const api=new URL(process.env.API_TARGET??"http://127.0.0.1:8080");
const port=Number(process.env.FRONTEND_PORT??3000);
const files=new Map([["/","index.html"],["/staff","index.html"],["/index.html","index.html"],["/styles.css","styles.css"],["/app.js","app.js"],["/api.js","api.js"],["/components.js","components.js"],["/assets/cradle-of-choice.webp","assets/cradle-of-choice.webp"]]);
const types={html:"text/html; charset=utf-8",css:"text/css; charset=utf-8",js:"application/javascript; charset=utf-8",webp:"image/webp"};
http.createServer(async(req,res)=>{
  const path=new URL(req.url,"http://localhost").pathname;
  if(path.startsWith("/api/")||path==="/health"){
    const upstream=http.request(api,{path:req.url,method:req.method,headers:req.headers},incoming=>{
      res.writeHead(incoming.statusCode,incoming.headers);incoming.pipe(res);
    });
    // Let the local browser report its own timeout before closing the upstream.
    upstream.setTimeout(46000,()=>upstream.destroy());
    upstream.on("error",()=>{if(!res.headersSent)res.writeHead(502,{"Content-Type":"application/json"});res.end(JSON.stringify({message:"API unavailable"}));});
    req.pipe(upstream);return;
  }
  const file=files.get(path);
  if(req.method!=="GET"||!file){res.writeHead(404);res.end();return;}
  try{const bytes=await readFile(join(root,file));res.writeHead(200,{"Content-Type":types[file.split(".").pop()],"X-Content-Type-Options":"nosniff","Cache-Control":"no-store"});res.end(bytes);}
  catch{res.writeHead(500);res.end();}
}).listen(port,"127.0.0.1",()=>console.log("Frontend preview: http://127.0.0.1:"+port));
