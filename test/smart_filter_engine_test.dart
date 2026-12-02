// Run with: dart run test/smart_filter_engine_test.dart
import 'dart:convert';

import '../lib/library_models.dart';
import '../lib/smart_filter_engine.dart';

void check(bool ok, String name) {
  if (!ok) throw StateError('FAILED: $name');
  print('ok  $name');
}

TrackContext t(String id, String artist, String album, String genre, int year,
        {int rating = 0, bool liked = false, int plays = 0, DateTime? last}) =>
    TrackContext(
      song: Song(id: id, path: '/m/$id.mp3', title: id, artist: artist, album: album, genre: genre, year: year, duration: const Duration(minutes: 3)),
      rating: rating,
      liked: liked,
      playCount: plays,
      lastPlayed: last,
    );

void main() {
  const engine = SmartFilterEngine();
  final now = DateTime.utc(2025, 1, 31);
  final lib = [
    t('a1', 'Radiohead', 'OK Computer', 'Rock', 1997, rating: 5, liked: true, plays: 20, last: now.subtract(const Duration(days: 2))),
    t('a2', 'Radiohead', 'Kid A', 'Electronic', 2000, rating: 4, plays: 5, last: now.subtract(const Duration(days: 40))),
    t('b1', 'Portishead', 'Dummy', 'Trip Hop', 1994, rating: 3),
    t('c1', 'Nirvana', 'Nevermind', 'Rock', 1991, rating: 1),
    t('d1', 'Daft Punk', 'Discovery', 'Electronic', 2001, liked: true, plays: 8),
  ];
  List<String> ids(Iterable<TrackContext> l) => [for (final x in l) x.song.id];

  final and = SmartFilter(root: const SmartRuleGroup(rules: [
    SmartRule(SmartField.genre, SmartOp.equals, 'rock'),
    SmartRule(SmartField.rating, SmartOp.greaterOrEqual, 4),
  ]));
  check(ids(engine.apply(lib, and, now: now)).join() == 'a1', 'AND rules');

  final or = SmartFilter(
    root: const SmartRuleGroup(match: SmartMatch.any, rules: [
      SmartRule(SmartField.year, SmartOp.between, 1990, 1995),
      SmartRule(SmartField.liked, SmartOp.equals, true),
    ]),
    sort: SmartSort.year,
  );
  check(ids(engine.apply(lib, or, now: now)).join(',') == 'c1,b1,a1,d1', 'OR + sort');

  final nested = SmartFilter(root: const SmartRuleGroup(rules: [
    SmartRule(SmartField.artist, SmartOp.contains, 'radio'),
  ], groups: [
    SmartRuleGroup(match: SmartMatch.any, rules: [
      SmartRule(SmartField.lastPlayed, SmartOp.inLastDays, 7),
      SmartRule(SmartField.lastPlayed, SmartOp.notInLastDays, 30),
    ]),
  ]));
check(ids(engine.apply(lib, nested, now: now)).join(',') == 'a1,a2', 'nested + dates');

  final never = SmartFilter(root: const SmartRuleGroup(rules: [SmartRule(SmartField.lastPlayed, SmartOp.never)]));
  check(ids(engine.apply(lib, never, now: now)).join(',') == 'b1,c1,d1', 'never played');

  final limited = SmartFilter(root: const SmartRuleGroup(), sort: SmartSort.playCount, descending: true, limit: 2);
  check(ids(engine.apply(lib, limited, now: now)).join(',') == 'a1,d1', 'sort desc + limit');

  final round = SmartFilter.fromJson((jsonDecode(jsonEncode(or.toJson())) as Map).cast());
  check(ids(engine.apply(lib, round, now: now)).join(',') == 'c1,b1,a1,d1', 'JSON round trip');

  final mix = engine.personalMix(lib, size: 10, now: now, seed: 1);
  check(!ids(mix).contains('c1') && mix.length == 4, 'personal mix drops 1-star');

  final im = engine.instantMix(lib, SeedKind.song, 'a1', size: 3, randomSeed: 1);
  check(im.first.song.id == 'a1' && ids(im)[1] == 'a2', 'instant mix from song');
  check(engine.instantMix(lib, SeedKind.artist, 'radiohead', size: 2).length == 2, 'instant mix from artist');
  check(engine.instantMix(lib, SeedKind.album, 'nope').isEmpty, 'instant mix unknown seed');

  final q = engine.smartQueue(lib, lib[0], SmartQueueMode.similarArtist, exclude: ['d1'], count: 3, seed: 1);
  check(ids(q).first == 'a2' && !ids(q).contains('d1') && !ids(q).contains('a1') && !ids(q).contains('c1'), 'smart queue');

  final era = engine.smartFlow(lib, ['a1'], SmartFlowMode.era, fromYear: 2000, toYear: 2009, seed: 1);
  check(ids(era).toSet().containsAll({'a2', 'd1'}) && era.length == 2, 'smart flow era');
  final art = engine.smartFlow(lib, ['a1'], SmartFlowMode.artist, artist: 'Radiohead');
  check(ids(art).join() == 'a2', 'smart flow artist');

  final stats = engine.stats([
    PlayEvent(songId: 'a1', playedAt: now, listened: const Duration(minutes: 30)),
    PlayEvent(songId: 'a1', playedAt: now, listened: const Duration(minutes: 30)),
    PlayEvent(songId: 'a2', playedAt: now, listened: const Duration(hours: 1)),
  ], [for (final x in lib) x.song]);
  check(stats.topArtists.first.name == 'Radiohead' && stats.topArtists.first.plays == 3, 'top artists');
  check(stats.topSongs.first.name == 'a1' && stats.totalHours == 2.0, 'top songs + hours');
}
