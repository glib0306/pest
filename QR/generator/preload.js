'use strict';
const { contextBridge, ipcRenderer } = require('electron');

/* The window never passes file paths or signed text back to the main process: signed results are saved by token. */
contextBridge.exposeInMainWorld('gpi', {
  init: () => ipcRenderer.invoke('init'),
  findKey: (keyId) => ipcRenderer.invoke('key:find', keyId),
  browseKey: (keyId) => ipcRenderer.invoke('key:browse', keyId),
  checkMachine: (text) => ipcRenderer.invoke('machine:check', text),
  newId: (machine) => ipcRenderer.invoke('license:newId', machine),
  signLicense: (spec) => ipcRenderer.invoke('license:sign', spec),
  signActivation: (request, keyId) => ipcRenderer.invoke('activation:sign', request, keyId),
  saveBmp: (token, img, ask) => ipcRenderer.invoke('bmp:save', token, img, ask),
  chooseOutput: () => ipcRenderer.invoke('output:choose'),
  readLog: () => ipcRenderer.invoke('log:read'),
  show: (file) => ipcRenderer.invoke('shell:show', file),
  copy: (text) => ipcRenderer.invoke('clipboard:write', text),
  paste: () => ipcRenderer.invoke('clipboard:read'),
});
