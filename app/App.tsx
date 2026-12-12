/**
 * The first try (2026-12-12): does a phone get songs straight from YouTube, with no server between?
 * Search, tap a song: the player lookup, the whole file fetched with a Range (as the server does it; without one
 * YouTube throttles), played from the phone's own disk by Android's player (player.ts). Every step is timed on
 * the screen.
 *
 * @format
 */
import React, { useEffect, useRef, useState } from 'react';
import { FlatList, PermissionsAndroid, Platform, Pressable, StatusBar, StyleSheet, Text, TextInput, View } from 'react-native';
import { SafeAreaProvider, SafeAreaView } from 'react-native-safe-area-context';
import ReactNativeBlobUtil from 'react-native-blob-util';
import { Player, onPlayer, PlayerState } from './player';
// @ts-ignore the server's own modules, plain JavaScript
import * as yt from '../yt.js';
// @ts-ignore
import * as m from '../music.js';

const SONGS = 'EgWKAQIIAWoQEBAQBRAJEAoQBBAVEA4QEQ=='; // the "Songs" filter, as main.js
type Song = { id: string; title: string; artist: string; album?: string; len?: number; art?: string };

yt.config.log = () => {};

/** the song's audio as a file on this phone: asked for from this phone's address, fetched whole */
async function fetchSong(id: string, say: (s: string) => void): Promise<string> {
  let t = Date.now();
  const s = await yt.stream(id);
  say(`player: ${s.client}, ${s.mime}, ${(s.size / 1e6).toFixed(1)} MB, ${Date.now() - t} ms`);
  const path = `${ReactNativeBlobUtil.fs.dirs.CacheDir}/${id}.${s.mime === 'audio/mp4' ? 'm4a' : 'webm'}`;
  if (await ReactNativeBlobUtil.fs.exists(path)) {
    say('file: already here');
    return path;
  }
  t = Date.now();
  const r = await ReactNativeBlobUtil.config({ path }).fetch('GET', s.url, {
    Range: `bytes=0-${s.size - 1}`,
    'User-Agent': s.ua,
  });
  const status = r.info().status;
  const size = Number((await ReactNativeBlobUtil.fs.stat(path)).size);
  if ((status !== 206 && status !== 200) || size !== s.size) {
    await ReactNativeBlobUtil.fs.unlink(path).catch(() => {});
    // why: which address the URL was made for, and what plain fetch gets with the same headers
    const u = new URL(s.url);
    say(`url for ip ${(u.searchParams.get('ip') || '?').replace(/[0-9a-f]+[.:][0-9a-f]+$/i, 'x.x')}, client ${u.searchParams.get('c')}`);
    try {
      const p = await fetch(s.url, { headers: { Range: 'bytes=0-1023', 'User-Agent': s.ua } });
      say(`plain fetch: ${p.status}, ${(await p.arrayBuffer()).byteLength} bytes`);
      const me = await (await fetch('https://icanhazip.com')).text();
      say(`this phone: ${me.trim().replace(/[0-9a-f]+[.:][0-9a-f]+$/i, 'x.x')}`);
    } catch (e: any) {
      say(`plain fetch: ${e.message}`);
    }
    throw new Error(`fetch answered ${status}, ${size} of ${s.size} bytes`);
  }
  const ms = Date.now() - t;
  say(`file: ${(size / 1e6).toFixed(1)} MB in ${ms} ms (${((size * 8) / ms / 1000).toFixed(1)} Mbit/s)`);
  return path;
}

export default function App() {
  const [q, setQ] = useState('a-ha take on me');
  const [songs, setSongs] = useState<Song[]>([]);
  const [lines, setLines] = useState<string[]>([]);
  const busy = useRef(false);
  const say = (s: string) => setLines(l => [...l.slice(-11), s]);

  const [now, setNow] = useState<PlayerState | null>(null);
  useEffect(() => {
    if (Platform.OS === 'android' && Number(Platform.Version) >= 33) {
      PermissionsAndroid.request(PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS).catch(() => {});
    }
    return onPlayer(setNow, e => say(`player FAILED: ${e.message}`));
  }, []);

  async function search() {
    const t = Date.now();
    try {
      const found: Song[] = m.searchSongs(await yt.call('search', { query: q, params: SONGS }, { music: true })).filter(Boolean) as Song[];
      setSongs(found);
      say(`search: ${found.length} songs, ${Date.now() - t} ms`);
    } catch (e: any) {
      say(`search FAILED: ${e.message}`);
    }
  }

  async function play(i: number) {
    if (busy.current) return;
    busy.current = true;
    const t = Date.now();
    try {
      const s = songs[i];
      say(`— ${s.title}`);
      const path = await fetchSong(s.id, say);
      await Player.setQueue([{ id: s.id, url: `file://${path}`, title: s.title, artist: s.artist, album: s.album || '', artwork: s.art || '' }], 0);
      say(`playing after ${Date.now() - t} ms`);
      // the next one ready before it's needed
      const n = songs[i + 1];
      if (n) {
        const next = await fetchSong(n.id, say);
        await Player.add([{ id: n.id, url: `file://${next}`, title: n.title, artist: n.artist, album: n.album || '', artwork: n.art || '' }]);
        say(`next ready: ${n.title}`);
      }
    } catch (e: any) {
      say(`FAILED: ${e.message}`);
    } finally {
      busy.current = false;
    }
  }

  return (
    <SafeAreaProvider>
      <StatusBar barStyle="light-content" />
      <SafeAreaView style={st.page}>
        <View style={st.row}>
          <TextInput style={st.input} value={q} onChangeText={setQ} onSubmitEditing={search} returnKeyType="search" placeholderTextColor="#888" />
          <Pressable style={st.btn} onPress={search}>
            <Text style={st.btnText}>Search</Text>
          </Pressable>
        </View>
        <FlatList
          style={st.list}
          data={songs}
          keyExtractor={s => s.id}
          renderItem={({ item, index }) => (
            <Pressable style={st.song} onPress={() => play(index)}>
              <Text style={st.title} numberOfLines={1}>{item.title}</Text>
              <Text style={st.sub} numberOfLines={1}>{[item.artist, item.album].filter(Boolean).join(' • ')}</Text>
            </Pressable>
          )}
        />
        <Pressable style={st.now} onPress={() => (now?.wanted ? Player.pause() : Player.play())}>
          <Text style={st.nowText} numberOfLines={1}>
            {now?.id ? `${now.playing ? '▶' : '❚❚'} ${songs.find(x => x.id === now.id)?.title || now.id}  ${Math.floor(now.position)} / ${Math.floor(now.duration)} s  (${now.index + 1} of ${now.count}, ${now.state})` : 'nothing playing'}
          </Text>
        </Pressable>
        <View style={st.log}>
          {lines.map((l, k) => (
            <Text key={k} style={st.logLine}>{l}</Text>
          ))}
        </View>
      </SafeAreaView>
    </SafeAreaProvider>
  );
}

const st = StyleSheet.create({
  page: { flex: 1, backgroundColor: '#111' },
  row: { flexDirection: 'row', padding: 10, gap: 8 },
  input: { flex: 1, backgroundColor: '#222', color: '#fff', borderRadius: 8, paddingHorizontal: 12, height: 44 },
  btn: { backgroundColor: '#3b6', borderRadius: 8, paddingHorizontal: 16, justifyContent: 'center' },
  btnText: { color: '#000', fontWeight: '600' },
  list: { flex: 1 },
  song: { paddingHorizontal: 14, paddingVertical: 10 },
  title: { color: '#fff', fontSize: 16 },
  sub: { color: '#999', fontSize: 13 },
  now: { backgroundColor: '#1c2a1c', padding: 12 },
  nowText: { color: '#fff', fontSize: 13 },
  log: { backgroundColor: '#000', padding: 8, minHeight: 150 },
  logLine: { color: '#8f8', fontFamily: 'monospace', fontSize: 11 },
});
