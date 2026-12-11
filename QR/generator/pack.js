'use strict';
/** Builds "QR/GPI License Generator-win32-x64/GPI License Generator.exe" (npm run pack). Works on Node 12. */
const path = require('path');
const packager = require('electron-packager');

packager({
  dir: __dirname,
  name: 'GPI License Generator',
  platform: 'win32',
  arch: 'x64',
  out: path.resolve(__dirname, '..'),
  overwrite: true,
  asar: true,
  prune: true,
  icon: path.join(__dirname, 'assets', 'icon.ico'),
  ignore: [/^\/test($|\/)/, /^\/pack\.js$/],
  appCopyright: 'GPI',
  win32metadata: { CompanyName: 'GPI', FileDescription: 'GPI License Generator', ProductName: 'GPI License Generator' },
}).then((dirs) => console.log('built: ' + dirs.join(', ')))
  .catch((e) => { console.error(e); process.exit(1); });
