import { cp, mkdir, rm } from "node:fs/promises";
import { fileURLToPath } from "node:url";
const root=new URL("../",import.meta.url);
const dist=fileURLToPath(new URL("dist/",root));
await rm(dist,{recursive:true,force:true});
await mkdir(dist,{recursive:true});
await cp(fileURLToPath(new URL("src/",root)),dist,{recursive:true});
console.log("Built frontend/dist");
