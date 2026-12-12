/**
 * @format
 */
import 'react-native-url-polyfill/auto'; // yt.js reads a stream URL's expiry with URL.searchParams
import { AppRegistry } from 'react-native';
import TrackPlayer from 'react-native-track-player';
import App from './App';
import { playbackService } from './service';
import { name as appName } from './app.json';

// yt.js gives each request a time limit this way; Hermes doesn't have it
if (!AbortSignal.timeout) {
  AbortSignal.timeout = ms => {
    const c = new AbortController();
    setTimeout(() => c.abort(), ms);
    return c.signal;
  };
}

AppRegistry.registerComponent(appName, () => App);
TrackPlayer.registerPlaybackService(() => playbackService);
