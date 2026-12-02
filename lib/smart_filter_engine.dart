import 'dart:math';

import 'library_models.dart';

/// Per-track user data joined with the catalog [Song] (likes, rating, history).
class TrackContext {
  const TrackContext({
    required this.song,
    this.rating = 0,
    this.liked = false,
    this.playCount = 0,
    this.lastPlayed,
    this.addedAt,
    this.style,
  });

  final Song song;

  /// 0 = unrated, 1..5 stars.
  final int rating;
  final bool liked;
  final int playCount;
  final DateTime? lastPlayed;
  final DateTime? addedAt;

  /// Free-form style tag (e.g. "Shoegaze"), distinct from the genre.
  final String? style;
}

enum SmartField {
  title,
  artist,
  album,
  genre,
  style,
  composer,
  year,
  rating,
  liked,
  playCount,
  lastPlayed,
  addedAt,
  durationSeconds,
}

enum SmartOp {
  equals,
  notEquals,
  contains,
  notContains,
  startsWith,
  greaterThan,
  greaterOrEqual,
  lessThan,
  lessOrEqual,
  between,
  inLastDays,
  notInLastDays,
  never,
}

enum SmartMatch { all, any }

enum SmartSort { none, title, artist, album, year, rating, playCount, lastPlayed, addedAt, random }

T _enumByName<T extends Enum>(List<T> values, Object? name, T fallback) {
  for (final v in values) {
    if (v.name == name) return v;
  }
  return fallback;
}

/// A single condition, e.g. `year between 1990 and 1999`.
///
/// [value]/[value2] are strings for text fields, numbers for numeric fields,
/// bool for [SmartField.liked] and day counts for [SmartOp.inLastDays].
class SmartRule {
  const SmartRule(this.field, this.op, [this.value, this.value2]);

  final SmartField field;
  final SmartOp op;
  final Object? value;
  final Object? value2;

  factory SmartRule.fromJson(Map<String, Object?> j) => SmartRule(
        _enumByName(SmartField.values, j['field'], SmartField.title),
        _enumByName(SmartOp.values, j['op'], SmartOp.equals),
        j['value'],
        j['value2'],
      );

  Map<String, Object?> toJson() => {
        'field': field.name,
        'op': op.name,
        if (value != null) 'value': value,
        if (value2 != null) 'value2': value2,
      };
}

/// A combinable group: rules and nested groups joined with AND ([SmartMatch.all])
/// or OR ([SmartMatch.any]). An empty group matches everything.
class SmartRuleGroup {
  const SmartRuleGroup({
    this.match = SmartMatch.all,
    this.rules = const [],
    this.groups = const [],
  });

  final SmartMatch match;
  final List<SmartRule> rules;
  final List<SmartRuleGroup> groups;

  factory SmartRuleGroup.fromJson(Map<String, Object?> j) => SmartRuleGroup(
        match: _enumByName(SmartMatch.values, j['match'], SmartMatch.all),
        rules: [
          for (final r in (j['rules'] as List? ?? const []))
            SmartRule.fromJson((r as Map).cast<String, Object?>()),
        ],
        groups: [
          for (final g in (j['groups'] as List? ?? const []))
            SmartRuleGroup.fromJson((g as Map).cast<String, Object?>()),
        ],
      );

  Map<String, Object?> toJson() => {
        'match': match.name,
        'rules': [for (final r in rules) r.toJson()],
        'groups': [for (final g in groups) g.toJson()],
      };
}

/// Rule tree plus ordering and size limit. Persisted as JSON in
/// `playlists.smartRulesJson` (Room) so smart playlists re-evaluate on demand.
class SmartFilter {
  const SmartFilter({
    this.root = const SmartRuleGroup(),
    this.sort = SmartSort.none,
    this.descending = false,
    this.limit,
  });

  final SmartRuleGroup root;
  final SmartSort sort;
  final bool descending;
  final int? limit;

  factory SmartFilter.fromJson(Map<String, Object?> j) => SmartFilter(
        root: SmartRuleGroup.fromJson(
            ((j['root'] as Map?) ?? const {}).cast<String, Object?>()),
        sort: _enumByName(SmartSort.values, j['sort'], SmartSort.none),
        descending: j['descending'] == true,
        limit: (j['limit'] as num?)?.toInt(),
      );

  Map<String, Object?> toJson() => {
        'root': root.toJson(),
        'sort': sort.name,
        'descending': descending,
        if (limit != null) 'limit': limit,
      };
}

class PlayEvent {
  const PlayEvent({
    required this.songId,
    required this.playedAt,
    this.listened = Duration.zero,
  });

  final String songId;
  final DateTime playedAt;
  final Duration listened;
}

class RankedEntry {
  const RankedEntry(this.name, this.plays, this.listened);

  final String name;
  final int plays;
  final Duration listened;
}

class ListeningStats {
  const ListeningStats({
    required this.topSongs,
    required this.topAlbums,
    required this.topArtists,
    required this.totalListened,
    required this.totalPlays,
  });

  /// Most played first. Song entries are keyed by song id.
  final List<RankedEntry> topSongs;
  final List<RankedEntry> topAlbums;
  final List<RankedEntry> topArtists;
  final Duration totalListened;
  final int totalPlays;

  double get totalHours => totalListened.inMilliseconds / Duration.millisecondsPerHour;
}

enum SmartQueueMode { similarGenre, similarArtist, random }

enum SmartFlowMode { random, era, artist }

enum SeedKind { song, artist, album }

String _norm(String? s) => (s ?? '').trim().toLowerCase();

class SmartFilterEngine {
  const SmartFilterEngine();

  // ---------------------------------------------------------------- filters

  bool matches(TrackContext t, SmartRuleGroup group, {DateTime? now}) {
    final clock = now ?? DateTime.now();
    final results = <bool>[
      for (final r in group.rules) _matchRule(t, r, clock),
      for (final g in group.groups) matches(t, g, now: clock),
    ];
    if (results.isEmpty) return true;
    return group.match == SmartMatch.all
        ? results.every((r) => r)
        : results.any((r) => r);
  }

  /// Applies [filter] to [library]: match, sort, then limit.
  List<TrackContext> apply(
    Iterable<TrackContext> library,
    SmartFilter filter, {
    DateTime? now,
    int? seed,
  }) {
    final clock = now ?? DateTime.now();
    final out = [
      for (final t in library)
        if (matches(t, filter.root, now: clock)) t,
    ];
    _sort(out, filter.sort, filter.descending, seed);
    final limit = filter.limit;
    return limit != null && limit >= 0 && limit < out.length
        ? out.sublist(0, limit)
        : out;
  }

  void _sort(List<TrackContext> list, SmartSort sort, bool desc, int? seed) {
    if (sort == SmartSort.none) return;
    if (sort == SmartSort.random) {
      list.shuffle(Random(seed));
      return;
    }
    int cmpStr(String? a, String? b) => _norm(a).compareTo(_norm(b));
    int cmpDate(DateTime? a, DateTime? b) => (a ?? DateTime.fromMillisecondsSinceEpoch(0))
        .compareTo(b ?? DateTime.fromMillisecondsSinceEpoch(0));
    int Function(TrackContext, TrackContext) cmp;
    switch (sort) {
      case SmartSort.title:
        cmp = (a, b) => cmpStr(a.song.title, b.song.title);
      case SmartSort.artist:
        cmp = (a, b) => cmpStr(a.song.artist, b.song.artist);
      case SmartSort.album:
        cmp = (a, b) => cmpStr(a.song.album, b.song.album);
      case SmartSort.year:
        cmp = (a, b) => (a.song.year ?? 0).compareTo(b.song.year ?? 0);
      case SmartSort.rating:
        cmp = (a, b) => a.rating.compareTo(b.rating);
      case SmartSort.playCount:
        cmp = (a, b) => a.playCount.compareTo(b.playCount);
      case SmartSort.lastPlayed:
        cmp = (a, b) => cmpDate(a.lastPlayed, b.lastPlayed);
      case SmartSort.addedAt:
        cmp = (a, b) => cmpDate(a.addedAt, b.addedAt);
      case SmartSort.none:
      case SmartSort.random:
        return;
    }
    // Stable on ties: fall back to original index.
    final indexed = {for (var i = 0; i < list.length; i++) list[i]: i};
    list.sort((a, b) {
      final c = cmp(a, b);
      if (c != 0) return desc ? -c : c;
      return indexed[a]!.compareTo(indexed[b]!);
    });
  }

  bool _matchRule(TrackContext t, SmartRule r, DateTime now) {
    switch (r.field) {
      case SmartField.title:
        return _text(t.song.title, r);
      case SmartField.artist:
        return _textAny([t.song.artist, t.song.displayArtist, ...t.song.albumArtists], r);
      case SmartField.album:
        return _text(t.song.album, r);
      case SmartField.genre:
        return _text(t.song.genre, r);
      case SmartField.style:
        return _text(t.style, r);
      case SmartField.composer:
        return _text(t.song.composer, r);
      case SmartField.year:
        return _number(t.song.year, r);
      case SmartField.rating:
        return _number(t.rating, r);
      case SmartField.playCount:
        return _number(t.playCount, r);
      case SmartField.durationSeconds:
        return _number(t.song.duration.inSeconds, r);
      case SmartField.liked:
        final want = r.value is bool ? r.value as bool : true;
        return r.op == SmartOp.notEquals ? t.liked != want : t.liked == want;
      case SmartField.lastPlayed:
        return _date(t.lastPlayed, r, now);
      case SmartField.addedAt:
        return _date(t.addedAt, r, now);
    }
  }

  bool _text(String? raw, SmartRule r) => _textAny([raw], r);

  bool _textAny(List<String?> raws, SmartRule r) {
    final values = [for (final v in raws) if (_norm(v).isNotEmpty) _norm(v)];
    final needle = _norm(r.value?.toString());
    switch (r.op) {
      case SmartOp.equals:
        return values.any((v) => v == needle);
      case SmartOp.notEquals:
        return !values.any((v) => v == needle);
      case SmartOp.contains:
        return values.any((v) => v.contains(needle));
      case SmartOp.notContains:
        return !values.any((v) => v.contains(needle));
      case SmartOp.startsWith:
        return values.any((v) => v.startsWith(needle));
      case SmartOp.never:
        return values.isEmpty;
      default:
        return false;
    }
  }

  num? _num(Object? v) => v is num ? v : (v is String ? num.tryParse(v) : null);

  bool _number(num? actual, SmartRule r) {
    final a = _num(r.value);
    final b = _num(r.value2);
    if (r.op == SmartOp.never) return actual == null || actual == 0;
    if (actual == null || a == null) return r.op == SmartOp.notEquals;
    switch (r.op) {
      case SmartOp.equals:
        return actual == a;
      case SmartOp.notEquals:
        return actual != a;
      case SmartOp.greaterThan:
        return actual > a;
      case SmartOp.greaterOrEqual:
        return actual >= a;
      case SmartOp.lessThan:
        return actual < a;
      case SmartOp.lessOrEqual:
        return actual <= a;
      case SmartOp.between:
        if (b == null) return false;
        return actual >= min(a, b) && actual <= max(a, b);
      default:
        return false;
    }
  }

  bool _date(DateTime? actual, SmartRule r, DateTime now) {
    final days = _num(r.value)?.toInt();
    switch (r.op) {
      case SmartOp.never:
        return actual == null;
      case SmartOp.inLastDays:
        return actual != null && days != null && !actual.isBefore(now.subtract(Duration(days: days)));
      case SmartOp.notInLastDays:
        return actual == null || (days != null && actual.isBefore(now.subtract(Duration(days: days))));
      default:
        return false;
    }
  }

  // ------------------------------------------------------------------ stats

  ListeningStats stats(Iterable<PlayEvent> events, Iterable<Song> catalog) {
    final byId = {for (final s in catalog) s.id: s};
    final songs = <String, _Acc>{};
    final albums = <String, _Acc>{};
    final artists = <String, _Acc>{};
    var total = Duration.zero;
    var plays = 0;
    for (final e in events) {
      total += e.listened;
      plays++;
      songs.putIfAbsent(e.songId, _Acc.new).add(e.listened);
      final s = byId[e.songId];
      if (s == null) continue;
      if (s.album != null) {
        albums.putIfAbsent('${s.album} — ${s.shownArtist}', _Acc.new).add(e.listened);
      }
      artists.putIfAbsent(s.shownArtist, _Acc.new).add(e.listened);
    }
    List<RankedEntry> rank(Map<String, _Acc> m) {
      final l = [for (final e in m.entries) RankedEntry(e.key, e.value.plays, e.value.listened)];
      l.sort((a, b) {
        final c = b.plays.compareTo(a.plays);
        return c != 0 ? c : a.name.compareTo(b.name);
      });
      return l;
    }

    return ListeningStats(
      topSongs: rank(songs),
      topAlbums: rank(albums),
      topArtists: rank(artists),
      totalListened: total,
      totalPlays: plays,
    );
  }

  // ------------------------------------------------------------------ mixes

  /// Personal mix from likes, ratings, play history and favorite artists/genres.
  List<TrackContext> personalMix(
    Iterable<TrackContext> library, {
    int size = 50,
    DateTime? now,
    int? seed,
  }) {
    final clock = now ?? DateTime.now();
    final all = library.toList();
    final artistAffinity = <String, double>{};
    final genreAffinity = <String, double>{};
    for (final t in all) {
      final w = _affinity(t);
      if (w <= 0) continue;
      artistAffinity.update(_norm(t.song.artist), (v) => v + w, ifAbsent: () => w);
      if (_norm(t.song.genre).isNotEmpty) {
        genreAffinity.update(_norm(t.song.genre), (v) => v + w, ifAbsent: () => w);
      }
    }
    final maxA = artistAffinity.values.fold<double>(1, max);
    final maxG = genreAffinity.values.fold<double>(1, max);
    final rnd = Random(seed);
    final scored = <MapEntry<TrackContext, double>>[];
    for (final t in all) {
      if (t.rating == 1) continue; // 1 star = actively disliked
      var score = _affinity(t) +
          3 * (artistAffinity[_norm(t.song.artist)] ?? 0) / maxA +
          2 * (genreAffinity[_norm(t.song.genre)] ?? 0) / maxG;
      final last = t.lastPlayed;
      if (last != null && clock.difference(last).inHours < 12) score -= 2; // avoid repeats
      score += rnd.nextDouble(); // jitter so mixes vary
      scored.add(MapEntry(t, score));
    }
    scored.sort((a, b) => b.value.compareTo(a.value));
    return [for (final e in scored.take(max(0, size))) e.key];
  }

  double _affinity(TrackContext t) {
    var w = 0.0;
    if (t.liked) w += 3;
    if (t.rating >= 4) w += t.rating - 3.0; // 4 -> 1, 5 -> 2
    if (t.rating == 3) w += 0.5;
    w += min(t.playCount, 50) / 10.0;
    return w;
  }

  /// Instant mix from a song, artist or album: seed tracks first (song only),
  /// then the most similar tracks, falling back to random.
  List<TrackContext> instantMix(
    Iterable<TrackContext> library,
    SeedKind kind,
    String seed, {
    int size = 50,
    int? randomSeed,
  }) {
    final all = library.toList();
    final key = _norm(seed);
    final seeds = <TrackContext>[
      for (final t in all)
        if (switch (kind) {
          SeedKind.song => t.song.id == seed,
          SeedKind.artist => _norm(t.song.artist) == key || _norm(t.song.displayArtist) == key,
          SeedKind.album => _norm(t.song.album) == key,
        })
          t,
    ];
    if (seeds.isEmpty) return const [];
    final seedIds = {for (final s in seeds) s.song.id};
    final artists = {for (final s in seeds) _norm(s.song.artist)};
    final genres = {for (final s in seeds) if (_norm(s.song.genre).isNotEmpty) _norm(s.song.genre)};
    final years = [for (final s in seeds) if (s.song.year != null) s.song.year!];
    final rnd = Random(randomSeed);

    double sim(TrackContext t) {
      var s = 0.0;
      if (artists.contains(_norm(t.song.artist))) s += 3;
      if (genres.contains(_norm(t.song.genre))) s += 2;
      if (years.isNotEmpty && t.song.year != null) {
        final d = years.map((y) => (y - t.song.year!).abs()).reduce(min);
        if (d <= 5) s += 1 - d / 6;
      }
      if (t.liked) s += 0.5;
      return s + rnd.nextDouble() * 0.5;
    }

    final rest = [for (final t in all) if (!seedIds.contains(t.song.id)) t];
    final scored = {for (final t in rest) t: sim(t)};
    rest.sort((a, b) => scored[b]!.compareTo(scored[a]!));
    final head = kind == SeedKind.song ? seeds : (seeds.toList()..shuffle(rnd));
    return [...head, ...rest].take(max(0, size)).toList();
  }

  // ------------------------------------------------- smart queue / smart flow

  /// Tracks to append when the queue runs out ("Continuous Playback" replacement).
  List<TrackContext> smartQueue(
    Iterable<TrackContext> library,
    TrackContext current,
    SmartQueueMode mode, {
    Iterable<String> exclude = const [],
    int count = 10,
    int? seed,
  }) {
    final skip = {...exclude, current.song.id};
    final pool = [for (final t in library) if (!skip.contains(t.song.id) && t.rating != 1) t];
    final rnd = Random(seed);
    List<TrackContext> pick(bool Function(TrackContext) test) {
      final l = pool.where(test).toList()..shuffle(rnd);
      return l;
    }

    List<TrackContext> out;
    switch (mode) {
      case SmartQueueMode.similarGenre:
        final g = _norm(current.song.genre);
        out = g.isEmpty ? [] : pick((t) => _norm(t.song.genre) == g);
      case SmartQueueMode.similarArtist:
        final a = _norm(current.song.artist);
        out = pick((t) => _norm(t.song.artist) == a);
      case SmartQueueMode.random:
        out = pick((_) => true);
    }
    if (out.length < count) {
      final have = {for (final t in out) t.song.id};
      out.addAll(pick((t) => !have.contains(t.song.id)));
    }
    return out.take(max(0, count)).toList();
  }

  /// Extends [queue] using an adaptive mode: random, a specific era (years
  /// [fromYear]..[toYear]) or a specific [artist]. Never repeats queued tracks.
  List<TrackContext> smartFlow(
    Iterable<TrackContext> library,
    Iterable<String> queueIds,
    SmartFlowMode mode, {
    int? fromYear,
    int? toYear,
    String? artist,
    int count = 20,
    int? seed,
  }) {
    final queued = queueIds.toSet();
    var pool = [for (final t in library) if (!queued.contains(t.song.id) && t.rating != 1) t];
    switch (mode) {
      case SmartFlowMode.random:
        break;
      case SmartFlowMode.era:
        if (fromYear == null && toYear == null) return const [];
        final lo = fromYear ?? toYear!;
        final hi = toYear ?? fromYear!;
        pool = [
          for (final t in pool)
            if (t.song.year != null && t.song.year! >= min(lo, hi) && t.song.year! <= max(lo, hi)) t,
        ];
      case SmartFlowMode.artist:
        final a = _norm(artist);
        if (a.isEmpty) return const [];
        pool = [for (final t in pool) if (_norm(t.song.artist) == a || _norm(t.song.displayArtist) == a) t];
    }
    pool.shuffle(Random(seed));
    return pool.take(max(0, count)).toList();
  }
}

class _Acc {
  int plays = 0;
  Duration listened = Duration.zero;

  void add(Duration d) {
    plays++;
    listened += d;
  }
}
