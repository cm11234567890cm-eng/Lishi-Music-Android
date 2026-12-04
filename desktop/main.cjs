"use strict";
const {app,BrowserWindow,shell,session}=require("electron");
const path=require("node:path");
function openExternal(raw){try{const u=new URL(raw);if(u.protocol==="https:"&&!u.username&&!u.password)shell.openExternal(u.href).catch(()=>{})}catch{}}
function create(){
const win=new BrowserWindow({width:1160,height:800,minWidth:700,minHeight:480,title:"Global Music",webPreferences:{contextIsolation:true,sandbox:true,nodeIntegration:false,webSecurity:true}});
win.webContents.setWindowOpenHandler(({url})=>{openExternal(url);return{action:"deny"}});
win.webContents.on("will-navigate",(e,url)=>{e.preventDefault();openExternal(url)});
win.loadFile(path.join(__dirname,"web","index.html"));
}
app.whenReady().then(()=>{session.defaultSession.setPermissionRequestHandler((_wc,_permission,callback)=>callback(false));session.defaultSession.setPermissionCheckHandler(()=>false);create();app.on("activate",()=>{if(BrowserWindow.getAllWindows().length===0)create()})});
app.on("window-all-closed",()=>{if(process.platform!=="darwin")app.quit()});
