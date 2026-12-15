'use strict';
const { contextBridge, ipcRenderer } = require('electron');

/* The window never passes file paths or signed text back to the main process: signed results are saved by token. */
contextBridge.exposeInMainWorld('gpi', {
  init: () => ipcRenderer.invoke('init'),
  checkMachine: (text) => ipcRenderer.invoke('machine:check', text),
  signLicense: (spec) => ipcRenderer.invoke('license:sign', spec),
  licenceCost: (scope) => ipcRenderer.invoke('license:cost', scope),
  saveBmp: (token, img, ask) => ipcRenderer.invoke('bmp:save', token, img, ask),
  chooseOutput: () => ipcRenderer.invoke('output:choose'),
  readLog: () => ipcRenderer.invoke('log:read'),
  exportLog: () => ipcRenderer.invoke('log:export'),
  packageSelfCheck: () => ipcRenderer.invoke('package:selfcheck'),
  packageChoose: (type) => ipcRenderer.invoke('package:choose', type),
  packageBuild: (spec) => ipcRenderer.invoke('package:build', spec),
  show: (file) => ipcRenderer.invoke('shell:show', file),
  copy: (text) => ipcRenderer.invoke('clipboard:write', text),
  paste: () => ipcRenderer.invoke('clipboard:read'),
});
