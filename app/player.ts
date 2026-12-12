// The player: Android's own (android/…/PlaybackService.kt, PlayerModule.kt). It plays a queue of songs by
// itself, also with the screen locked; this is the JavaScript side.
import { DeviceEventEmitter, NativeModules } from 'react-native';

export type Track = { id: string; url: string; title: string; artist: string; album: string; artwork: string };
export type PlayerState = {
  playing: boolean; // sound is coming out
  wanted: boolean; // the listener wants it to play (it may be loading)
  state: 'idle' | 'loading' | 'ready' | 'ended';
  index: number;
  count: number;
  id: string | null;
  position: number; // seconds
  duration: number;
};

export const Player: {
  setQueue(tracks: Track[], index: number): Promise<void>;
  add(tracks: Track[]): Promise<void>;
  play(): Promise<void>;
  pause(): Promise<void>;
  seekTo(seconds: number): Promise<void>;
  next(): Promise<void>;
  previous(): Promise<void>;
  jump(index: number): Promise<void>;
  getState(): Promise<PlayerState>;
} = NativeModules.Player;

/** told whenever the player changes (and of its errors); returns what stops the telling */
export function onPlayer(change: (s: PlayerState) => void, error?: (e: { message: string; id: string | null }) => void) {
  const subs = [DeviceEventEmitter.addListener('player', change)];
  if (error) subs.push(DeviceEventEmitter.addListener('playerError', error));
  return () => subs.forEach(s => s.remove());
}
