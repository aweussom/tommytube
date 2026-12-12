const path = require('path');
const { getDefaultConfig, mergeConfig } = require('@react-native/metro-config');

// The app uses the same YouTube and parsing code as the server (../yt.js, ../music.js, …) until this moves to its
// own repository: Metro may read the repository root, and packages those files import are found in app/node_modules.
const root = path.resolve(__dirname, '..');
const config = {
  watchFolders: [root],
  resolver: {
    nodeModulesPaths: [path.resolve(__dirname, 'node_modules')],
    blockList: [/[\\/]tommytube[\\/](state|seed|test|deploy|public)[\\/].*/],
  },
};

module.exports = mergeConfig(getDefaultConfig(__dirname), config);
