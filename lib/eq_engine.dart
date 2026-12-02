import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;
import 'dart:typed_data';

enum EqChannel { stereo, left, right }

enum EqBandKind { graphic, parametric }

enum EqFilterType { peaking, lowShelf, highShelf }

enum GeqMode { bands5, bands10, bands15, bands31, bands256Expert }

enum EqOutputDeviceType { headphones, speakers, usb, bluetooth, unknown }

enum EqCrossfeedMode { binaural, transaural }

abstract class IEqBand {
  String get id;

  EqBandKind get kind;

  EqFilterType get filterType;

  EqChannel get channel;

  double get frequencyHz;

  double get gainDb;

  double get q;

  bool get enabled;
}

abstract class IEqPreset {
  String get id;

  String get name;

  String get source;

  double get preampDb;

  List<IEqBand> get bands;
}

abstract class IEqProfile {
  String get id;

  String get name;

  bool get enabled;

  bool get expertMode;

  GeqMode get geqMode;

  int get geqExpertBandCount;

  List<IEqBand> get geqBands;

  List<IEqBand> get peqBands;

  List<IEqPreset> get presets;

  double get preampDb;

  EqCompressorSettings get compressor;

  EqLimiterSettings get limiter;

  EqCrossfeedSettings get crossfeed;

  EqVirtualizerSettings get virtualizer;

  EqBassBoostSettings get bassBoost;

  bool get mono;

  double get speed;

  double get pitchSemitones;
}

class EqBand implements IEqBand {
  const EqBand({
    required this.id,
    required this.kind,
    this.filterType = EqFilterType.peaking,
    this.channel = EqChannel.stereo,
    required this.frequencyHz,
    required this.gainDb,
    this.q = 1.0,
    this.enabled = true,
  });

  @override
  final String id;

  @override
  final EqBandKind kind;

  @override
  final EqFilterType filterType;

  @override
  final EqChannel channel;

  @override
  final double frequencyHz;

  @override
  final double gainDb;

  @override
  final double q;

  @override
  final bool enabled;

  EqBand copyWith({
    String? id,
    EqBandKind? kind,
    EqFilterType? filterType,
    EqChannel? channel,
    double? frequencyHz,
    double? gainDb,
    double? q,
    bool? enabled,
  }) {
    return EqBand(
      id: id ?? this.id,
      kind: kind ?? this.kind,
      filterType: filterType ?? this.filterType,
      channel: channel ?? this.channel,
      frequencyHz: frequencyHz ?? this.frequencyHz,
      gainDb: gainDb ?? this.gainDb,
      q: q ?? this.q,
      enabled: enabled ?? this.enabled,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'id': id,
      'kind': kind.name,
      'filterType': filterType.name,
      'channel': channel.name,
      'frequencyHz': frequencyHz,
      'gainDb': gainDb,
      'q': q,
      'enabled': enabled,
    };
  }

  static EqBand fromJson(Map<String, dynamic> json) {
    return EqBand(
      id: (json['id'] as String?) ?? 'band',
      kind: _enumByName(EqBandKind.values, json['kind'] as String?, EqBandKind.parametric),
      filterType: _enumByName(
        EqFilterType.values,
        json['filterType'] as String?,
        EqFilterType.peaking,
      ),
      channel: _enumByName(EqChannel.values, json['channel'] as String?, EqChannel.stereo),
      frequencyHz: _asDouble(json['frequencyHz'], fallback: 1000),
      gainDb: _asDouble(json['gainDb']),
      q: _asDouble(json['q'], fallback: 1.0),
      enabled: json['enabled'] != false,
    );
  }
}

class EqPreset implements IEqPreset {
  EqPreset({
    required this.id,
    required this.name,
    this.source = 'manual',
    this.preampDb = 0,
    List<EqBand> bands = const <EqBand>[],
  }) : _bands = List<EqBand>.unmodifiable(bands);

  @override
  final String id;

  @override
  final String name;

  @override
  final String source;

  @override
  final double preampDb;

  final List<EqBand> _bands;

  @override
  List<IEqBand> get bands => _bands;

  List<EqBand> get typedBands => _bands;

  EqPreset copyWith({
    String? id,
    String? name,
    String? source,
    double? preampDb,
    List<EqBand>? bands,
  }) {
    return EqPreset(
      id: id ?? this.id,
      name: name ?? this.name,
      source: source ?? this.source,
      preampDb: preampDb ?? this.preampDb,
      bands: bands ?? _bands,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'id': id,
      'name': name,
      'source': source,
      'preampDb': preampDb,
      'bands': _bands.map((band) => band.toJson()).toList(),
    };
  }

  static EqPreset fromJson(Map<String, dynamic> json) {
    final rawBands = (json['bands'] as List?) ?? const <dynamic>[];
    return EqPreset(
      id: (json['id'] as String?) ?? 'preset',
      name: (json['name'] as String?) ?? 'Preset',
      source: (json['source'] as String?) ?? 'manual',
      preampDb: _asDouble(json['preampDb']),
      bands: rawBands
          .whereType<Map>()
          .map((item) => EqBand.fromJson(item.cast<String, dynamic>()))
          .toList(),
    );
  }
}

class EqCompressorSettings {
  const EqCompressorSettings({
    this.enabled = false,
    this.ratio = 2.0,
    this.thresholdDb = -18.0,
    this.kneeDb = 6.0,
    this.makeupGainDb = 0.0,
    this.attackMs = 10.0,
    this.releaseMs = 120.0,
  });

  final bool enabled;
  final double ratio;
  final double thresholdDb;
  final double kneeDb;
  final double makeupGainDb;
  final double attackMs;
  final double releaseMs;

  EqCompressorSettings normalized() {
    return EqCompressorSettings(
      enabled: enabled,
      ratio: ratio.clamp(1.0, 20.0).toDouble(),
      thresholdDb: thresholdDb.clamp(-60.0, 0.0).toDouble(),
      kneeDb: kneeDb.clamp(0.0, 24.0).toDouble(),
      makeupGainDb: makeupGainDb.clamp(-12.0, 24.0).toDouble(),
      attackMs: attackMs.clamp(0.1, 200.0).toDouble(),
      releaseMs: releaseMs.clamp(5.0, 1000.0).toDouble(),
    );
  }

  EqCompressorSettings copyWith({
    bool? enabled,
    double? ratio,
    double? thresholdDb,
    double? kneeDb,
    double? makeupGainDb,
    double? attackMs,
    double? releaseMs,
  }) {
    return EqCompressorSettings(
      enabled: enabled ?? this.enabled,
      ratio: ratio ?? this.ratio,
      thresholdDb: thresholdDb ?? this.thresholdDb,
      kneeDb: kneeDb ?? this.kneeDb,
      makeupGainDb: makeupGainDb ?? this.makeupGainDb,
      attackMs: attackMs ?? this.attackMs,
      releaseMs: releaseMs ?? this.releaseMs,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'enabled': enabled,
      'ratio': ratio,
      'thresholdDb': thresholdDb,
      'kneeDb': kneeDb,
      'makeupGainDb': makeupGainDb,
      'attackMs': attackMs,
      'releaseMs': releaseMs,
    };
  }

  static EqCompressorSettings fromJson(Map<String, dynamic>? json) {
    if (json == null) return const EqCompressorSettings();
    return EqCompressorSettings(
      enabled: json['enabled'] == true,
      ratio: _asDouble(json['ratio'], fallback: 2.0),
      thresholdDb: _asDouble(json['thresholdDb'], fallback: -18.0),
      kneeDb: _asDouble(json['kneeDb'], fallback: 6.0),
      makeupGainDb: _asDouble(json['makeupGainDb']),
      attackMs: _asDouble(json['attackMs'], fallback: 10.0),
      releaseMs: _asDouble(json['releaseMs'], fallback: 120.0),
    ).normalized();
  }
}

class EqLimiterSettings {
  const EqLimiterSettings({
    this.enabled = true,
    this.thresholdDb = -1.0,
    this.releaseMs = 80.0,
  });

  final bool enabled;
  final double thresholdDb;
  final double releaseMs;

  EqLimiterSettings normalized() {
    return EqLimiterSettings(
      enabled: enabled,
      thresholdDb: thresholdDb.clamp(-18.0, 0.0).toDouble(),
      releaseMs: releaseMs.clamp(5.0, 500.0).toDouble(),
    );
  }

  EqLimiterSettings copyWith({
    bool? enabled,
    double? thresholdDb,
    double? releaseMs,
  }) {
    return EqLimiterSettings(
      enabled: enabled ?? this.enabled,
      thresholdDb: thresholdDb ?? this.thresholdDb,
      releaseMs: releaseMs ?? this.releaseMs,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'enabled': enabled,
      'thresholdDb': thresholdDb,
      'releaseMs': releaseMs,
    };
  }

  static EqLimiterSettings fromJson(Map<String, dynamic>? json) {
    if (json == null) return const EqLimiterSettings();
    return EqLimiterSettings(
      enabled: json['enabled'] != false,
      thresholdDb: _asDouble(json['thresholdDb'], fallback: -1.0),
      releaseMs: _asDouble(json['releaseMs'], fallback: 80.0),
    ).normalized();
  }
}

class EqCrossfeedSettings {
  const EqCrossfeedSettings({
    this.enabled = false,
    this.mode = EqCrossfeedMode.binaural,
    this.strength = 0.35,
    this.delayMs = 0.25,
    this.lowpassHz = 700.0,
  });

  final bool enabled;
  final EqCrossfeedMode mode;
  final double strength;
  final double delayMs;
  final double lowpassHz;

  EqCrossfeedSettings normalized() {
    return EqCrossfeedSettings(
      enabled: enabled,
      mode: mode,
      strength: strength.clamp(0.0, 1.0).toDouble(),
      delayMs: delayMs.clamp(0.0, 3.0).toDouble(),
      lowpassHz: lowpassHz.clamp(200.0, 3000.0).toDouble(),
    );
  }

  EqCrossfeedSettings copyWith({
    bool? enabled,
    EqCrossfeedMode? mode,
    double? strength,
    double? delayMs,
    double? lowpassHz,
  }) {
    return EqCrossfeedSettings(
      enabled: enabled ?? this.enabled,
      mode: mode ?? this.mode,
      strength: strength ?? this.strength,
      delayMs: delayMs ?? this.delayMs,
      lowpassHz: lowpassHz ?? this.lowpassHz,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'enabled': enabled,
      'mode': mode.name,
      'strength': strength,
      'delayMs': delayMs,
      'lowpassHz': lowpassHz,
    };
  }

  static EqCrossfeedSettings fromJson(Map<String, dynamic>? json) {
    if (json == null) return const EqCrossfeedSettings();
    return EqCrossfeedSettings(
      enabled: json['enabled'] == true,
      mode: _enumByName(
        EqCrossfeedMode.values,
        json['mode'] as String?,
        EqCrossfeedMode.binaural,
      ),
      strength: _asDouble(json['strength'], fallback: 0.35),
      delayMs: _asDouble(json['delayMs'], fallback: 0.25),
      lowpassHz: _asDouble(json['lowpassHz'], fallback: 700),
    ).normalized();
  }
}

class EqVirtualizerSettings {
  const EqVirtualizerSettings({
    this.enabled = false,
    this.width = 0.4,
    this.mix = 1.0,
  });

  final bool enabled;
  final double width;
  final double mix;

  EqVirtualizerSettings normalized() {
    return EqVirtualizerSettings(
      enabled: enabled,
      width: width.clamp(0.0, 2.0).toDouble(),
      mix: mix.clamp(0.0, 1.0).toDouble(),
    );
  }

  EqVirtualizerSettings copyWith({
    bool? enabled,
    double? width,
    double? mix,
  }) {
    return EqVirtualizerSettings(
      enabled: enabled ?? this.enabled,
      width: width ?? this.width,
      mix: mix ?? this.mix,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'enabled': enabled,
      'width': width,
      'mix': mix,
    };
  }

  static EqVirtualizerSettings fromJson(Map<String, dynamic>? json) {
    if (json == null) return const EqVirtualizerSettings();
    return EqVirtualizerSettings(
      enabled: json['enabled'] == true,
      width: _asDouble(json['width'], fallback: 0.4),
      mix: _asDouble(json['mix'], fallback: 1.0),
    ).normalized();
  }
}

class EqBassBoostSettings {
  const EqBassBoostSettings({
    this.enabled = false,
    this.gainDb = 0.0,
    this.cutoffHz = 105.0,
  });

  final bool enabled;
  final double gainDb;
  final double cutoffHz;

  EqBassBoostSettings normalized() {
    return EqBassBoostSettings(
      enabled: enabled,
      gainDb: gainDb.clamp(0.0, 18.0).toDouble(),
      cutoffHz: cutoffHz.clamp(40.0, 250.0).toDouble(),
    );
  }

  EqBassBoostSettings copyWith({
    bool? enabled,
    double? gainDb,
    double? cutoffHz,
  }) {
    return EqBassBoostSettings(
      enabled: enabled ?? this.enabled,
      gainDb: gainDb ?? this.gainDb,
      cutoffHz: cutoffHz ?? this.cutoffHz,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'enabled': enabled,
      'gainDb': gainDb,
      'cutoffHz': cutoffHz,
    };
  }

  static EqBassBoostSettings fromJson(Map<String, dynamic>? json) {
    if (json == null) return const EqBassBoostSettings();
    return EqBassBoostSettings(
      enabled: json['enabled'] == true,
      gainDb: _asDouble(json['gainDb']),
      cutoffHz: _asDouble(json['cutoffHz'], fallback: 105.0),
    ).normalized();
  }
}

class EqProfile implements IEqProfile {
  EqProfile({
    required this.id,
    required this.name,
    this.enabled = true,
    this.expertMode = false,
    this.geqMode = GeqMode.bands10,
    this.geqExpertBandCount = 128,
    List<EqBand> geqBands = const <EqBand>[],
    List<EqBand> peqBands = const <EqBand>[],
    List<EqPreset> presets = const <EqPreset>[],
    this.preampDb = 0,
    this.compressor = const EqCompressorSettings(),
    this.limiter = const EqLimiterSettings(),
    this.crossfeed = const EqCrossfeedSettings(),
    this.virtualizer = const EqVirtualizerSettings(),
    this.bassBoost = const EqBassBoostSettings(),
    this.mono = false,
    this.speed = 1.0,
    this.pitchSemitones = 0.0,
  }) : _geqBands = List<EqBand>.unmodifiable(geqBands),
       _peqBands = List<EqBand>.unmodifiable(peqBands),
       _presets = List<EqPreset>.unmodifiable(presets);

  @override
  final String id;

  @override
  final String name;

  @override
  final bool enabled;

  @override
  final bool expertMode;

  @override
  final GeqMode geqMode;

  @override
  final int geqExpertBandCount;

  final List<EqBand> _geqBands;
  final List<EqBand> _peqBands;
  final List<EqPreset> _presets;

  @override
  List<IEqBand> get geqBands => _geqBands;

  List<EqBand> get typedGeqBands => _geqBands;

  @override
  List<IEqBand> get peqBands => _peqBands;

  List<EqBand> get typedPeqBands => _peqBands;

  @override
  List<IEqPreset> get presets => _presets;

  List<EqPreset> get typedPresets => _presets;

  @override
  final double preampDb;

  @override
  final EqCompressorSettings compressor;

  @override
  final EqLimiterSettings limiter;

  @override
  final EqCrossfeedSettings crossfeed;

  @override
  final EqVirtualizerSettings virtualizer;

  @override
  final EqBassBoostSettings bassBoost;

  @override
  final bool mono;

  @override
  final double speed;

  @override
  final double pitchSemitones;

  static EqProfile flat({
    String id = 'default',
    String name = 'Plano',
    bool expertMode = false,
    GeqMode geqMode = GeqMode.bands10,
  }) {
    return EqProfile(
      id: id,
      name: name,
      expertMode: expertMode,
      geqMode: geqMode,
      geqExpertBandCount: expertMode ? 128 : 31,
      geqBands: EqBandFactory.graphicBandsForMode(geqMode),
      peqBands: EqBandFactory.parametricBands(
        count: expertMode ? 10 : 10,
      ),
    ).normalized();
  }

  EqProfile normalized() {
    final maxPeq = expertMode ? 64 : 10;
    final minPeq = 10;
    final desiredPeq = math.max(minPeq, math.min(maxPeq, _peqBands.length)).toInt();
    final normalizedPeq = _normalizePeq(desiredPeq);
    final normalizedGeq = _normalizeGeq();

    return EqProfile(
      id: id,
      name: name,
      enabled: enabled,
      expertMode: expertMode,
      geqMode: geqMode,
      geqExpertBandCount: geqMode == GeqMode.bands256Expert
          ? geqExpertBandCount.clamp(32, 256).toInt()
          : geqMode.bandCount,
      geqBands: normalizedGeq,
      peqBands: normalizedPeq,
      presets: _presets,
      preampDb: preampDb.clamp(-24.0, 24.0).toDouble(),
      compressor: compressor.normalized(),
      limiter: limiter.normalized(),
      crossfeed: crossfeed.normalized(),
      virtualizer: virtualizer.normalized(),
      bassBoost: bassBoost.normalized(),
      mono: mono,
      speed: speed.clamp(0.5, 3.0).toDouble(),
      pitchSemitones: pitchSemitones.clamp(-12.0, 12.0).toDouble(),
    );
  }

  EqProfile copyWith({
    String? id,
    String? name,
    bool? enabled,
    bool? expertMode,
    GeqMode? geqMode,
    int? geqExpertBandCount,
    List<EqBand>? geqBands,
    List<EqBand>? peqBands,
    List<EqPreset>? presets,
    double? preampDb,
    EqCompressorSettings? compressor,
    EqLimiterSettings? limiter,
    EqCrossfeedSettings? crossfeed,
    EqVirtualizerSettings? virtualizer,
    EqBassBoostSettings? bassBoost,
    bool? mono,
    double? speed,
    double? pitchSemitones,
  }) {
    return EqProfile(
      id: id ?? this.id,
      name: name ?? this.name,
      enabled: enabled ?? this.enabled,
      expertMode: expertMode ?? this.expertMode,
      geqMode: geqMode ?? this.geqMode,
      geqExpertBandCount: geqExpertBandCount ?? this.geqExpertBandCount,
      geqBands: geqBands ?? _geqBands,
      peqBands: peqBands ?? _peqBands,
      presets: presets ?? _presets,
      preampDb: preampDb ?? this.preampDb,
      compressor: compressor ?? this.compressor,
      limiter: limiter ?? this.limiter,
      crossfeed: crossfeed ?? this.crossfeed,
      virtualizer: virtualizer ?? this.virtualizer,
      bassBoost: bassBoost ?? this.bassBoost,
      mono: mono ?? this.mono,
      speed: speed ?? this.speed,
      pitchSemitones: pitchSemitones ?? this.pitchSemitones,
    ).normalized();
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'id': id,
      'name': name,
      'enabled': enabled,
      'expertMode': expertMode,
      'geqMode': geqMode.name,
      'geqExpertBandCount': geqExpertBandCount,
      'geqBands': _geqBands.map((band) => band.toJson()).toList(),
      'peqBands': _peqBands.map((band) => band.toJson()).toList(),
      'presets': _presets.map((preset) => preset.toJson()).toList(),
      'preampDb': preampDb,
      'compressor': compressor.toJson(),
      'limiter': limiter.toJson(),
      'crossfeed': crossfeed.toJson(),
      'virtualizer': virtualizer.toJson(),
      'bassBoost': bassBoost.toJson(),
      'mono': mono,
      'speed': speed,
      'pitchSemitones': pitchSemitones,
    };
  }

  static EqProfile fromJson(Map<String, dynamic> json) {
    final geq = ((json['geqBands'] as List?) ?? const <dynamic>[])
        .whereType<Map>()
        .map((item) => EqBand.fromJson(item.cast<String, dynamic>()))
        .toList();
    final peq = ((json['peqBands'] as List?) ?? const <dynamic>[])
        .whereType<Map>()
        .map((item) => EqBand.fromJson(item.cast<String, dynamic>()))
        .toList();
    final presets = ((json['presets'] as List?) ?? const <dynamic>[])
        .whereType<Map>()
        .map((item) => EqPreset.fromJson(item.cast<String, dynamic>()))
        .toList();
    return EqProfile(
      id: (json['id'] as String?) ?? 'default',
      name: (json['name'] as String?) ?? 'Perfil',
      enabled: json['enabled'] != false,
      expertMode: json['expertMode'] == true,
      geqMode: _enumByName(GeqMode.values, json['geqMode'] as String?, GeqMode.bands10),
      geqExpertBandCount: _asInt(json['geqExpertBandCount'], fallback: 128),
      geqBands: geq,
      peqBands: peq,
      presets: presets,
      preampDb: _asDouble(json['preampDb']),
      compressor: EqCompressorSettings.fromJson(
        (json['compressor'] as Map?)?.cast<String, dynamic>(),
      ),
      limiter: EqLimiterSettings.fromJson(
        (json['limiter'] as Map?)?.cast<String, dynamic>(),
      ),
      crossfeed: EqCrossfeedSettings.fromJson(
        (json['crossfeed'] as Map?)?.cast<String, dynamic>(),
      ),
      virtualizer: EqVirtualizerSettings.fromJson(
        (json['virtualizer'] as Map?)?.cast<String, dynamic>(),
      ),
      bassBoost: EqBassBoostSettings.fromJson(
        (json['bassBoost'] as Map?)?.cast<String, dynamic>(),
      ),
      mono: json['mono'] == true,
      speed: _asDouble(json['speed'], fallback: 1.0),
      pitchSemitones: _asDouble(json['pitchSemitones']),
    ).normalized();
  }

  List<EqBand> _normalizePeq(int count) {
    final normalized = <EqBand>[];
    for (var index = 0; index < count; index++) {
      final source = index < _peqBands.length
          ? _peqBands[index]
          : EqBand(
              id: 'peq_${index + 1}',
              kind: EqBandKind.parametric,
              frequencyHz: EqBandFactory.parametricFrequencies[index % EqBandFactory.parametricFrequencies.length],
              gainDb: 0,
              q: 1.0,
            );
      normalized.add(
        source.copyWith(
          id: source.id.isEmpty ? 'peq_${index + 1}' : source.id,
          kind: EqBandKind.parametric,
          filterType: source.filterType,
          channel: source.channel,
          frequencyHz: source.frequencyHz.clamp(20.0, 22000.0).toDouble(),
          gainDb: source.gainDb.clamp(-24.0, 24.0).toDouble(),
          q: source.q.clamp(0.1, 18.0).toDouble(),
        ),
      );
    }
    return normalized;
  }

  List<EqBand> _normalizeGeq() {
    final centers = geqMode == GeqMode.bands256Expert
        ? EqBandFactory.logSpacedCenters(20.0, 20000.0, geqExpertBandCount.clamp(32, 256).toInt())
        : EqBandFactory.frequenciesForMode(geqMode);
    final sorted = _geqBands.toList()..sort((a, b) => a.frequencyHz.compareTo(b.frequencyHz));
    final normalized = <EqBand>[];
    for (var i = 0; i < centers.length; i++) {
      final source = i < sorted.length
          ? sorted[i]
          : EqBand(
              id: 'geq_${i + 1}',
              kind: EqBandKind.graphic,
              frequencyHz: centers[i],
              gainDb: 0,
              q: 1.0,
            );
      normalized.add(
        source.copyWith(
          id: source.id.isEmpty ? 'geq_${i + 1}' : source.id,
          kind: EqBandKind.graphic,
          channel: EqChannel.stereo,
          filterType: EqFilterType.peaking,
          frequencyHz: centers[i],
          gainDb: source.gainDb.clamp(-24.0, 24.0).toDouble(),
          q: source.q.clamp(0.3, 5.0).toDouble(),
        ),
      );
    }
    return normalized;
  }
}

class EqOutputDevice {
  const EqOutputDevice({
    required this.id,
    required this.type,
    this.name = '',
    this.sampleRate = 48000,
    this.channelCount = 2,
  });

  final String id;
  final EqOutputDeviceType type;
  final String name;
  final int sampleRate;
  final int channelCount;

  static const unknown = EqOutputDevice(
    id: 'default',
    type: EqOutputDeviceType.unknown,
    name: 'default',
  );

  EqOutputDevice copyWith({
    String? id,
    EqOutputDeviceType? type,
    String? name,
    int? sampleRate,
    int? channelCount,
  }) {
    return EqOutputDevice(
      id: id ?? this.id,
      type: type ?? this.type,
      name: name ?? this.name,
      sampleRate: sampleRate ?? this.sampleRate,
      channelCount: channelCount ?? this.channelCount,
    );
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'id': id,
      'type': type.name,
      'name': name,
      'sampleRate': sampleRate,
      'channelCount': channelCount,
    };
  }

  static EqOutputDevice fromJson(Map<String, dynamic> json) {
    return EqOutputDevice(
      id: (json['id'] as String?) ?? 'default',
      type: _enumByName(
        EqOutputDeviceType.values,
        json['type'] as String?,
        EqOutputDeviceType.unknown,
      ),
      name: (json['name'] as String?) ?? '',
      sampleRate: _asInt(json['sampleRate'], fallback: 48000),
      channelCount: _asInt(json['channelCount'], fallback: 2),
    );
  }
}

class EqPlaybackTransform {
  const EqPlaybackTransform({
    required this.speed,
    required this.pitchFactor,
    required this.pitchSemitones,
  });

  final double speed;
  final double pitchFactor;
  final double pitchSemitones;

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'speed': speed,
      'pitchFactor': pitchFactor,
      'pitchSemitones': pitchSemitones,
    };
  }
}

class EqProfileRegistry {
  EqProfileRegistry({EqProfile? defaultProfile})
    : _defaultProfile = (defaultProfile ?? EqProfile.flat()).normalized(),
      _activeProfile = (defaultProfile ?? EqProfile.flat()).normalized();

  final Map<String, EqProfile> _profilesByDevice = <String, EqProfile>{};
  EqProfile _defaultProfile;
  EqOutputDevice _activeOutput = EqOutputDevice.unknown;
  EqProfile _activeProfile;

  EqProfile get defaultProfile => _defaultProfile;

  EqProfile get activeProfile => _activeProfile;

  EqOutputDevice get activeOutput => _activeOutput;

  void setDefaultProfile(EqProfile profile) {
    _defaultProfile = profile.normalized();
    if (_activeOutput.type == EqOutputDeviceType.unknown && _activeOutput.id == EqOutputDevice.unknown.id) {
      _activeProfile = _defaultProfile;
    }
  }

  void bindProfileToDevice(EqOutputDevice device, EqProfile profile, {bool bindByType = true}) {
    final normalized = profile.normalized();
    _profilesByDevice[_deviceKey(device)] = normalized;
    if (bindByType) {
      _profilesByDevice[_deviceTypeKey(device.type)] = normalized;
    }
    if (_deviceKey(_activeOutput) == _deviceKey(device)) {
      _activeProfile = normalized;
    }
  }

  EqProfile resolveForDevice(EqOutputDevice device) {
    final byId = _profilesByDevice[_deviceKey(device)];
    if (byId != null) return byId;
    final byType = _profilesByDevice[_deviceTypeKey(device.type)];
    if (byType != null) return byType;
    return _defaultProfile;
  }

  EqProfile setActiveOutputDevice(EqOutputDevice device) {
    _activeOutput = device;
    _activeProfile = resolveForDevice(device);
    return _activeProfile;
  }

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'defaultProfile': _defaultProfile.toJson(),
      'activeOutput': _activeOutput.toJson(),
      'profilesByDevice': _profilesByDevice.map(
        (key, value) => MapEntry<String, dynamic>(key, value.toJson()),
      ),
    };
  }

  static EqProfileRegistry fromJson(Map<String, dynamic> json) {
    final registry = EqProfileRegistry(
      defaultProfile: EqProfile.fromJson(
        ((json['defaultProfile'] as Map?) ?? const <String, dynamic>{}).cast<String, dynamic>(),
      ),
    );

    final rawMap = (json['profilesByDevice'] as Map?)?.cast<String, dynamic>() ?? const <String, dynamic>{};
    rawMap.forEach((key, value) {
      if (value is Map<String, dynamic>) {
        registry._profilesByDevice[key] = EqProfile.fromJson(value);
      } else if (value is Map) {
        registry._profilesByDevice[key] = EqProfile.fromJson(value.cast<String, dynamic>());
      }
    });

    final rawOutput = (json['activeOutput'] as Map?)?.cast<String, dynamic>();
    registry._activeOutput = rawOutput == null ? EqOutputDevice.unknown : EqOutputDevice.fromJson(rawOutput);
    registry._activeProfile = registry.resolveForDevice(registry._activeOutput);
    return registry;
  }

  static String _deviceKey(EqOutputDevice device) => '${device.type.name}:${device.id}';

  static String _deviceTypeKey(EqOutputDeviceType type) => 'type:${type.name}';
}

class EqBandFactory {
  static const List<double> parametricFrequencies = <double>[
    31.25,
    62.5,
    125,
    250,
    500,
    1000,
    2000,
    4000,
    8000,
    16000,
  ];

  static List<double> frequenciesForMode(GeqMode mode) {
    switch (mode) {
      case GeqMode.bands5:
        return const <double>[60, 230, 910, 3600, 14000];
      case GeqMode.bands10:
        return const <double>[31.25, 62.5, 125, 250, 500, 1000, 2000, 4000, 8000, 16000];
      case GeqMode.bands15:
        return const <double>[25, 40, 63, 100, 160, 250, 400, 630, 1000, 1600, 2500, 4000, 6300, 10000, 16000];
      case GeqMode.bands31:
        return const <double>[
          20,
          25,
          31.5,
          40,
          50,
          63,
          80,
          100,
          125,
          160,
          200,
          250,
          315,
          400,
          500,
          630,
          800,
          1000,
          1250,
          1600,
          2000,
          2500,
          3150,
          4000,
          5000,
          6300,
          8000,
          10000,
          12500,
          16000,
          20000,
        ];
      case GeqMode.bands256Expert:
        return logSpacedCenters(20, 20000, 256);
    }
  }

  static List<double> logSpacedCenters(double fromHz, double toHz, int count) {
    if (count <= 1) return <double>[fromHz];
    final result = <double>[];
    final logFrom = math.log(fromHz);
    final logTo = math.log(toHz);
    final step = (logTo - logFrom) / (count - 1);
    for (var i = 0; i < count; i++) {
      result.add(math.exp(logFrom + step * i));
    }
    return result;
  }

  static List<EqBand> graphicBandsForMode(GeqMode mode, {int expertBandCount = 256}) {
    final frequencies = mode == GeqMode.bands256Expert
        ? logSpacedCenters(20, 20000, expertBandCount.clamp(32, 256).toInt())
        : frequenciesForMode(mode);
    return List<EqBand>.generate(frequencies.length, (index) {
      return EqBand(
        id: 'geq_${index + 1}',
        kind: EqBandKind.graphic,
        channel: EqChannel.stereo,
        frequencyHz: frequencies[index],
        gainDb: 0,
        q: 1.0,
      );
    });
  }

  static List<EqBand> parametricBands({int count = 10}) {
    final desired = count.clamp(1, 64).toInt();
    return List<EqBand>.generate(desired, (index) {
      return EqBand(
        id: 'peq_${index + 1}',
        kind: EqBandKind.parametric,
        filterType: EqFilterType.peaking,
        channel: EqChannel.stereo,
        frequencyHz: parametricFrequencies[index % parametricFrequencies.length],
        gainDb: 0,
        q: 1.0,
      );
    });
  }
}

class EqPresetParsers {
  static EqPreset parseGraphicEqText(
    String text, {
    String presetId = 'imported_graphiceq',
    String presetName = 'Imported GraphicEQ',
    String source = 'GraphicEQ.txt',
  }) {
    final normalized = text.replaceAll('\r', '');
    final preamp = _parsePreamp(normalized);

    final graphicMatch = RegExp(
      r'GraphicEQ:\s*([^\n]+(?:\n(?!\w+:).+)*)',
      caseSensitive: false,
      multiLine: true,
    ).firstMatch(normalized);
    if (graphicMatch == null) {
      throw const FormatException('GraphicEQ data not found.');
    }

    final payload = graphicMatch.group(1)!.replaceAll('\n', ' ');
    final pairPattern = RegExp(r'([0-9]+(?:\.[0-9]+)?)\s+([+-]?[0-9]+(?:\.[0-9]+)?)');
    final bands = <EqBand>[];
    var index = 1;
    for (final match in pairPattern.allMatches(payload)) {
      final frequency = double.tryParse(match.group(1) ?? '');
      final gain = double.tryParse(match.group(2) ?? '');
      if (frequency == null || gain == null) continue;
      bands.add(
        EqBand(
          id: 'geq_$index',
          kind: EqBandKind.graphic,
          channel: EqChannel.stereo,
          frequencyHz: frequency,
          gainDb: gain,
          q: 1.0,
        ),
      );
      index++;
    }
    if (bands.isEmpty) {
      throw const FormatException('GraphicEQ contains no valid bands.');
    }

    return EqPreset(
      id: presetId,
      name: presetName,
      source: source,
      preampDb: preamp,
      bands: bands,
    );
  }

  static EqPreset parseApoText(
    String text, {
    String presetId = 'imported_apo',
    String presetName = 'Imported APO',
    String source = 'Equalizer APO',
  }) {
    final lines = text.replaceAll('\r', '').split('\n');
    final bands = <EqBand>[];
    var preampDb = 0.0;
    var currentChannel = EqChannel.stereo;

    final preampRegex = RegExp(r'^Preamp:\s*([+-]?[0-9]+(?:\.[0-9]+)?)\s*dB', caseSensitive: false);
    final channelRegex = RegExp(r'^Channel:\s*([LR]{1,2})', caseSensitive: false);
    final filterRegex = RegExp(
      r'^Filter\s+\d+:\s*(ON|OFF)\s+([A-Z]{2})\s+Fc\s+([0-9]+(?:\.[0-9]+)?)\s*Hz\s+Gain\s+([+-]?[0-9]+(?:\.[0-9]+)?)\s*dB\s+Q\s+([0-9]+(?:\.[0-9]+)?)',
      caseSensitive: false,
    );

    var index = 1;
    for (final line in lines) {
      final preampMatch = preampRegex.firstMatch(line);
      if (preampMatch != null) {
        preampDb = double.tryParse(preampMatch.group(1) ?? '0') ?? 0;
        continue;
      }

      final channelMatch = channelRegex.firstMatch(line);
      if (channelMatch != null) {
        final raw = (channelMatch.group(1) ?? '').toUpperCase();
        if (raw == 'L') {
          currentChannel = EqChannel.left;
        } else if (raw == 'R') {
          currentChannel = EqChannel.right;
        } else {
          currentChannel = EqChannel.stereo;
        }
        continue;
      }

      final filterMatch = filterRegex.firstMatch(line);
      if (filterMatch == null) continue;
      if ((filterMatch.group(1) ?? '').toUpperCase() != 'ON') continue;

      final typeToken = (filterMatch.group(2) ?? 'PK').toUpperCase();
      final frequency = double.tryParse(filterMatch.group(3) ?? '');
      final gain = double.tryParse(filterMatch.group(4) ?? '');
      final q = double.tryParse(filterMatch.group(5) ?? '');
      if (frequency == null || gain == null || q == null) continue;

      bands.add(
        EqBand(
          id: 'peq_$index',
          kind: EqBandKind.parametric,
          filterType: _filterTypeFromToken(typeToken),
          channel: currentChannel,
          frequencyHz: frequency,
          gainDb: gain,
          q: q,
        ),
      );
      index++;
    }

    if (bands.isEmpty) {
      throw const FormatException('APO file does not contain valid parametric filters.');
    }

    return EqPreset(
      id: presetId,
      name: presetName,
      source: source,
      preampDb: preampDb,
      bands: bands,
    );
  }

  static EqFilterType _filterTypeFromToken(String token) {
    switch (token) {
      case 'LS':
        return EqFilterType.lowShelf;
      case 'HS':
        return EqFilterType.highShelf;
      default:
        return EqFilterType.peaking;
    }
  }

  static double _parsePreamp(String text) {
    final match = RegExp(r'Preamp:\s*([+-]?[0-9]+(?:\.[0-9]+)?)\s*dB', caseSensitive: false).firstMatch(text);
    return double.tryParse(match?.group(1) ?? '0') ?? 0;
  }
}

class AutoEqCatalogEntry {
  const AutoEqCatalogEntry({
    required this.id,
    required this.name,
    required this.source,
    required this.rank,
  });

  final int id;
  final String name;
  final String source;
  final int rank;

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'i': id,
      'n': name,
      's': source,
      'r': rank,
    };
  }

  static AutoEqCatalogEntry fromJson(Map<String, dynamic> json) {
    return AutoEqCatalogEntry(
      id: _asInt(json['i']),
      name: (json['n'] as String?) ?? '',
      source: (json['s'] as String?) ?? '',
      rank: _asInt(json['r'], fallback: -1),
    );
  }
}

class AutoEqDatabaseSnapshot {
  const AutoEqDatabaseSnapshot({
    required this.profileCount,
    required this.extractedFileCount,
    required this.packageUri,
    required this.updatedAt,
  });

  final int profileCount;
  final int extractedFileCount;
  final Uri packageUri;
  final DateTime updatedAt;

  Map<String, dynamic> toJson() {
    return <String, dynamic>{
      'profileCount': profileCount,
      'extractedFileCount': extractedFileCount,
      'packageUri': packageUri.toString(),
      'updatedAt': updatedAt.toIso8601String(),
    };
  }
}

class AutoEqRepository {
  AutoEqRepository({
    Directory? cacheDirectory,
    HttpClient? httpClient,
    Uri? indexUri,
    Uri? versionUri,
    Uri? packageUriFallback,
  }) : _cacheDirectory = cacheDirectory ??
           Directory(_joinPath(<String>[Directory.systemTemp.path, 'musica_autoeq_cache'])),
       _httpClient = httpClient ?? HttpClient(),
       _indexUri = indexUri ?? _defaultIndexUri,
       _versionUri = versionUri ?? _defaultVersionUri,
       _packageUriFallback = packageUriFallback ?? _defaultPackageUri;

  static final Uri _defaultIndexUri = Uri.parse(
    'https://raw.githubusercontent.com/ThePBone/AutoEqPackages/master/index.json',
  );
  static final Uri _defaultVersionUri = Uri.parse(
    'https://raw.githubusercontent.com/ThePBone/AutoEqPackages/master/version.json',
  );
  static final Uri _defaultPackageUri = Uri.parse(
    'https://github.com/timschneeb/AutoEqPackages/releases/latest/download/archive.tar.gz',
  );

  final Directory _cacheDirectory;
  final HttpClient _httpClient;
  final Uri _indexUri;
  final Uri _versionUri;
  final Uri _packageUriFallback;

  File get _indexFile => File(_joinPath(<String>[_cacheDirectory.path, 'index.json']));
  File get _versionFile => File(_joinPath(<String>[_cacheDirectory.path, 'version.json']));
  File get _archiveFile => File(_joinPath(<String>[_cacheDirectory.path, 'archive.tar.gz']));
  Directory get _profilesDirectory => Directory(_joinPath(<String>[_cacheDirectory.path, 'profiles']));

  Future<AutoEqDatabaseSnapshot> syncDatabase({bool force = false}) async {
    final catalog = await syncCatalog(force: force);
    final packageUri = await _resolvePackageUri(force: force);
    final extracted = await syncArchive(force: force, packageUri: packageUri);
    return AutoEqDatabaseSnapshot(
      profileCount: catalog.length,
      extractedFileCount: extracted,
      packageUri: packageUri,
      updatedAt: DateTime.now().toUtc(),
    );
  }

  Future<List<AutoEqCatalogEntry>> syncCatalog({bool force = false}) async {
    await _cacheDirectory.create(recursive: true);
    if (force || !await _indexFile.exists()) {
      final indexText = await _downloadString(_indexUri);
      await _indexFile.writeAsString(indexText, flush: true);
    }
    if (force || !await _versionFile.exists()) {
      final versionText = await _downloadString(_versionUri);
      await _versionFile.writeAsString(versionText, flush: true);
    }
    return readCatalog();
  }

  Future<List<AutoEqCatalogEntry>> readCatalog() async {
    if (!await _indexFile.exists()) return const <AutoEqCatalogEntry>[];
    final raw = await _indexFile.readAsString();
    final data = jsonDecode(raw);
    if (data is! List) return const <AutoEqCatalogEntry>[];
    return data
        .whereType<Map>()
        .map((item) => AutoEqCatalogEntry.fromJson(item.cast<String, dynamic>()))
        .toList();
  }

  Future<List<AutoEqCatalogEntry>> search(String query, {int limit = 50}) async {
    final items = await readCatalog();
    if (query.trim().isEmpty) {
      return items.take(limit.clamp(1, 200).toInt()).toList();
    }
    final needle = query.toLowerCase();
    final filtered = items.where((entry) {
      return entry.name.toLowerCase().contains(needle) || entry.source.toLowerCase().contains(needle);
    }).toList()
      ..sort((a, b) {
        final rankA = a.rank < 0 ? 9999 : a.rank;
        final rankB = b.rank < 0 ? 9999 : b.rank;
        final byRank = rankA.compareTo(rankB);
        if (byRank != 0) return byRank;
        return a.name.compareTo(b.name);
      });
    return filtered.take(limit.clamp(1, 200).toInt()).toList();
  }

  Future<int> syncArchive({bool force = false, Uri? packageUri}) async {
    await _cacheDirectory.create(recursive: true);
    final resolved = packageUri ?? await _resolvePackageUri(force: force);
    if (force || !await _archiveFile.exists()) {
      final bytes = await _downloadBytes(resolved);
      await _archiveFile.writeAsBytes(bytes, flush: true);
    }
    final archiveBytes = await _archiveFile.readAsBytes();
    if (force && await _profilesDirectory.exists()) {
      await _profilesDirectory.delete(recursive: true);
    }
    await _profilesDirectory.create(recursive: true);
    return _extractTarGz(Uint8List.fromList(archiveBytes), _profilesDirectory);
  }

  Future<String> loadGraphicEqText(int profileId) async {
    final index = await readCatalog();
    final entry = _findEntryById(index, profileId);
    if (entry == null) {
      throw ArgumentError('AutoEQ profile not found: $profileId');
    }
    final file = File(
      _joinPath(<String>[
        _profilesDirectory.path,
        entry.name,
        entry.source,
        'graphic.txt',
      ]),
    );
    if (!await file.exists()) {
      await syncArchive();
    }
    if (!await file.exists()) {
      throw FileSystemException('GraphicEQ file missing for profile $profileId', file.path);
    }
    return file.readAsString();
  }

  Future<EqPreset> loadGraphicEqPreset(int profileId) async {
    final catalog = await readCatalog();
    final entry = _findEntryById(catalog, profileId);
    if (entry == null) {
      throw ArgumentError('AutoEQ profile not found: $profileId');
    }
    final text = await loadGraphicEqText(profileId);
    return EqPresetParsers.parseGraphicEqText(
      text,
      presetId: 'autoeq_${entry.id}',
      presetName: entry.name,
      source: 'AutoEQ ${entry.source}',
    );
  }

  Future<Uri> _resolvePackageUri({bool force = false}) async {
    await _cacheDirectory.create(recursive: true);
    if (force || !await _versionFile.exists()) {
      final versionText = await _downloadString(_versionUri);
      await _versionFile.writeAsString(versionText, flush: true);
    }
    final raw = await _versionFile.readAsString();
    final data = jsonDecode(raw);
    if (data is List && data.isNotEmpty && data.first is Map) {
      final map = (data.first as Map).cast<String, dynamic>();
      final packageUrl = map['package_url'] as String?;
      if (packageUrl != null && packageUrl.isNotEmpty) {
        return Uri.parse(packageUrl);
      }
    }
    return _packageUriFallback;
  }

  Future<String> _downloadString(Uri uri) async {
    final response = await _httpGet(uri);
    final body = await response.transform(utf8.decoder).join();
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw HttpException('HTTP ${response.statusCode} while downloading $uri');
    }
    return body;
  }

  Future<List<int>> _downloadBytes(Uri uri) async {
    final response = await _httpGet(uri);
    final bytes = await _readResponseBytes(response);
    if (response.statusCode < 200 || response.statusCode >= 300) {
      throw HttpException('HTTP ${response.statusCode} while downloading $uri');
    }
    return bytes;
  }

  Future<HttpClientResponse> _httpGet(Uri uri) async {
    final request = await _httpClient.getUrl(uri);
    request.followRedirects = true;
    request.headers.set(HttpHeaders.userAgentHeader, 'musica-autoeq/1.0');
    return request.close();
  }

  Future<List<int>> _readResponseBytes(HttpClientResponse response) async {
    final chunks = <List<int>>[];
    var totalLength = 0;
    await for (final chunk in response) {
      chunks.add(chunk);
      totalLength += chunk.length;
    }
    final output = Uint8List(totalLength);
    var offset = 0;
    for (final chunk in chunks) {
      output.setRange(offset, offset + chunk.length, chunk);
      offset += chunk.length;
    }
    return output;
  }

  AutoEqCatalogEntry? _findEntryById(List<AutoEqCatalogEntry> entries, int id) {
    for (final entry in entries) {
      if (entry.id == id) return entry;
    }
    return null;
  }

  static int _extractTarGz(Uint8List archive, Directory target) {
    final tarBytes = Uint8List.fromList(gzip.decode(archive));
    var offset = 0;
    var files = 0;
    while (offset + 512 <= tarBytes.length) {
      final header = tarBytes.sublist(offset, offset + 512);
      if (_isAllZero(header)) break;
      final name = _tarString(header, 0, 100);
      final prefix = _tarString(header, 345, 155);
      final fullName = prefix.isEmpty ? name : '$prefix/$name';
      final safePath = _safeRelativePath(fullName);
      final mode = _tarString(header, 100, 8);
      final typeFlag = header[156];
      final sizeOctal = _tarString(header, 124, 12);
      final size = _parseOctal(sizeOctal);

      offset += 512;
      if (size < 0 || offset + size > tarBytes.length) {
        break;
      }
      final data = tarBytes.sublist(offset, offset + size);
      offset += size;
      final padding = (512 - (size % 512)) % 512;
      offset += padding;

      if (safePath == null) continue;
      if (typeFlag == 53) {
        Directory(_joinPath(<String>[target.path, safePath])).createSync(recursive: true);
        continue;
      }
      if (typeFlag != 48 && typeFlag != 0) continue;
      final file = File(_joinPath(<String>[target.path, safePath]));
      file.parent.createSync(recursive: true);
      file.writeAsBytesSync(data, flush: true);
      if (mode.isNotEmpty) {
        // No-op: permission bits are not portable in pure Dart for all platforms.
      }
      files++;
    }
    return files;
  }

  static bool _isAllZero(List<int> block) => block.every((value) => value == 0);

  static String _tarString(List<int> bytes, int start, int length) {
    final slice = bytes.sublist(start, start + length);
    final zeroIndex = slice.indexOf(0);
    final data = zeroIndex < 0 ? slice : slice.sublist(0, zeroIndex);
    return ascii.decode(data, allowInvalid: true).trim();
  }

  static int _parseOctal(String value) {
    final normalized = value.trim();
    if (normalized.isEmpty) return 0;
    return int.tryParse(normalized, radix: 8) ?? 0;
  }

  static String? _safeRelativePath(String input) {
    final normalized = input.replaceAll('\\', '/');
    if (normalized.isEmpty) return null;
    if (normalized.startsWith('/')) return null;
    final parts = normalized.split('/').where((part) => part.isNotEmpty);
    final clean = <String>[];
    for (final part in parts) {
      if (part == '.' || part == '..') return null;
      clean.add(part);
    }
    return clean.join(Platform.pathSeparator);
  }
}

class EqEngine64 {
  EqEngine64({EqProfileRegistry? profileRegistry})
    : _profileRegistry = profileRegistry ?? EqProfileRegistry() {
    _activeProfile = _profileRegistry.activeProfile.normalized();
  }

  final EqProfileRegistry _profileRegistry;
  late EqProfile _activeProfile;

  final _compressor = _CompressorRuntime();
  final _limiter = _LimiterRuntime();
  final _crossfeed = _CrossfeedRuntime();

  List<_StereoFilterRuntime> _geqFilters = const <_StereoFilterRuntime>[];
  List<_StereoFilterRuntime> _peqFilters = const <_StereoFilterRuntime>[];
  _StereoFilterRuntime? _bassFilter;
  int _preparedSampleRate = 48000;
  bool _dirty = true;

  EqProfile get activeProfile => _activeProfile;

  EqProfileRegistry get profileRegistry => _profileRegistry;

  EqPlaybackTransform get playbackTransform => EqPlaybackTransform(
    speed: _activeProfile.speed,
    pitchSemitones: _activeProfile.pitchSemitones,
    pitchFactor: math.pow(2.0, _activeProfile.pitchSemitones / 12.0).toDouble(),
  );

  List<String> get stageIds {
    final ids = <String>['preamp'];
    if (_activeProfile.typedGeqBands.any((band) => band.enabled)) {
      ids.add('graphic_eq_${_activeProfile.typedGeqBands.length}');
    }
    if (_activeProfile.typedPeqBands.any((band) => band.enabled)) {
      ids.add('parametric_eq_${_activeProfile.typedPeqBands.length}');
    }
    if (_activeProfile.bassBoost.enabled && _activeProfile.bassBoost.gainDb > 0) {
      ids.add('bass_boost');
    }
    if (_activeProfile.crossfeed.enabled && _activeProfile.crossfeed.strength > 0) {
      ids.add('crossfeed_${_activeProfile.crossfeed.mode.name}');
    }
    if (_activeProfile.virtualizer.enabled && _activeProfile.virtualizer.mix > 0) {
      ids.add('virtualizer');
    }
    if (_activeProfile.mono) {
      ids.add('mono');
    }
    if (_activeProfile.compressor.enabled) {
      ids.add('compressor');
    }
    if (_activeProfile.limiter.enabled) {
      ids.add('limiter');
    }
    return ids;
  }

  void setActiveProfile(EqProfile profile) {
    final normalized = profile.normalized();
    _profileRegistry.setDefaultProfile(normalized);
    final activeOutput = _profileRegistry.activeOutput;
    _profileRegistry.bindProfileToDevice(activeOutput, normalized, bindByType: false);
    _activeProfile = _profileRegistry.setActiveOutputDevice(activeOutput).normalized();
    _dirty = true;
  }

  void bindProfileToDevice(EqOutputDevice device, EqProfile profile, {bool bindByType = true}) {
    _profileRegistry.bindProfileToDevice(device, profile.normalized(), bindByType: bindByType);
    if (_profileRegistry.activeOutput.id == device.id && _profileRegistry.activeOutput.type == device.type) {
      _activeProfile = _profileRegistry.activeProfile.normalized();
      _dirty = true;
    }
  }

  EqProfile setActiveOutputDevice(EqOutputDevice device) {
    _activeProfile = _profileRegistry.setActiveOutputDevice(device).normalized();
    _dirty = true;
    return _activeProfile;
  }

  Map<String, dynamic> exportProfileState() => _profileRegistry.toJson();

  void importProfileState(Map<String, dynamic> json) {
    final restored = EqProfileRegistry.fromJson(json);
    _profileRegistry._profilesByDevice
      ..clear()
      ..addAll(restored._profilesByDevice);
    _profileRegistry.setDefaultProfile(restored.defaultProfile);
    _profileRegistry.setActiveOutputDevice(restored.activeOutput);

    if (_profileRegistry._profilesByDevice.isEmpty) {
      final entries = restored.toJson()['profilesByDevice'];
      if (entries is Map<String, dynamic>) {
        for (final entry in entries.entries) {
          final profileJson = entry.value;
          if (profileJson is Map<String, dynamic>) {
            _profileRegistry.bindProfileToDevice(
              _deviceFromRegistryKey(entry.key),
              EqProfile.fromJson(profileJson),
              bindByType: false,
            );
          }
        }
      }
    }
    _activeProfile = _profileRegistry.activeProfile.normalized();
    _dirty = true;
  }

  void applyPreset(EqPreset preset) {
    final geqBands = <EqBand>[];
    final peqBands = <EqBand>[];
    for (final band in preset.typedBands) {
      if (band.kind == EqBandKind.graphic) {
        geqBands.add(band);
      } else {
        peqBands.add(band);
      }
    }

    var updated = _activeProfile.copyWith(
      preampDb: preset.preampDb,
      presets: <EqPreset>[..._activeProfile.typedPresets.where((item) => item.id != preset.id), preset],
    );

    if (geqBands.isNotEmpty) {
      final geqMode = _geqModeForBandCount(geqBands.length);
      updated = updated.copyWith(
        geqMode: geqMode,
        geqExpertBandCount: geqMode == GeqMode.bands256Expert
            ? geqBands.length.clamp(32, 256).toInt()
            : geqMode.bandCount,
        geqBands: geqBands,
      );
    }
    if (peqBands.isNotEmpty) {
      updated = updated.copyWith(peqBands: peqBands);
    }
    setActiveProfile(updated);
  }

  Float64List process(
    Float64List interleaved, {
    int channelCount = 2,
    int sampleRate = 48000,
  }) {
    final channels = channelCount <= 0 ? 2 : channelCount;
    final profile = _activeProfile;
    if (!profile.enabled) return interleaved;
    if (interleaved.isEmpty) return interleaved;
    if (_dirty || _preparedSampleRate != sampleRate) {
      _prepare(sampleRate);
    }

    final preamp = _dbToLinear(profile.preampDb);
    final virtualizer = profile.virtualizer;
    final crossfeed = profile.crossfeed;
    final compressorEnabled = profile.compressor.enabled;
    final limiterEnabled = profile.limiter.enabled;

    for (var frame = 0; frame + channels - 1 < interleaved.length; frame += channels) {
      var left = interleaved[frame] * preamp;
      var right = channels > 1 ? interleaved[frame + 1] * preamp : left;

      for (final filter in _geqFilters) {
        final processed = filter.process(left, right);
        left = processed.$1;
        right = processed.$2;
      }
      for (final filter in _peqFilters) {
        final processed = filter.process(left, right);
        left = processed.$1;
        right = processed.$2;
      }
      final bassFilter = _bassFilter;
      if (bassFilter != null) {
        final processed = bassFilter.process(left, right);
        left = processed.$1;
        right = processed.$2;
      }

      if (crossfeed.enabled && channels > 1) {
        final mixed = _crossfeed.process(
          left,
          right,
          mode: crossfeed.mode,
          strength: crossfeed.strength,
          lowpassHz: crossfeed.lowpassHz,
        );
        left = mixed.$1;
        right = mixed.$2;
      }

      if (virtualizer.enabled && channels > 1 && virtualizer.mix > 0) {
        final mid = (left + right) * 0.5;
        final side = (left - right) * 0.5;
        final widened = side * (1.0 + virtualizer.width);
        final wetLeft = mid + widened;
        final wetRight = mid - widened;
        left = (left * (1.0 - virtualizer.mix)) + (wetLeft * virtualizer.mix);
        right = (right * (1.0 - virtualizer.mix)) + (wetRight * virtualizer.mix);
      }

      if (profile.mono && channels > 1) {
        final mono = (left + right) * 0.5;
        left = mono;
        right = mono;
      }

      if (compressorEnabled) {
        final compressed = _compressor.process(
          left,
          right,
          profile.compressor,
          sampleRate: sampleRate,
        );
        left = compressed.$1;
        right = compressed.$2;
      }

      if (limiterEnabled) {
        final limited = _limiter.process(
          left,
          right,
          profile.limiter,
          sampleRate: sampleRate,
        );
        left = limited.$1;
        right = limited.$2;
      }

      interleaved[frame] = left.clamp(-1.0, 1.0).toDouble();
      if (channels > 1) {
        interleaved[frame + 1] = right.clamp(-1.0, 1.0).toDouble();
      }
    }
    return interleaved;
  }

  void _prepare(int sampleRate) {
    final sr = sampleRate.clamp(8000, 384000).toInt();
    _preparedSampleRate = sr;
    final profile = _activeProfile;
    _geqFilters = profile.typedGeqBands
        .where((band) => band.enabled)
        .map((band) => _buildFilterRuntime(band, sr, isGraphic: true))
        .whereType<_StereoFilterRuntime>()
        .toList(growable: false);
    _peqFilters = profile.typedPeqBands
        .where((band) => band.enabled)
        .map((band) => _buildFilterRuntime(band, sr, isGraphic: false))
        .whereType<_StereoFilterRuntime>()
        .toList(growable: false);
    _bassFilter = null;
    if (profile.bassBoost.enabled && profile.bassBoost.gainDb > 0.001) {
      final band = EqBand(
        id: 'bass_boost',
        kind: EqBandKind.parametric,
        filterType: EqFilterType.lowShelf,
        channel: EqChannel.stereo,
        frequencyHz: profile.bassBoost.cutoffHz,
        gainDb: profile.bassBoost.gainDb,
        q: 0.707,
      );
      _bassFilter = _buildFilterRuntime(band, sr, isGraphic: false);
    }
    _compressor.reset();
    _limiter.reset();
    _crossfeed.prepare(sampleRate: sr, delayMs: profile.crossfeed.delayMs);
    _dirty = false;
  }

  _StereoFilterRuntime? _buildFilterRuntime(EqBand band, int sampleRate, {required bool isGraphic}) {
    final nyquist = sampleRate / 2.0;
    final frequency = band.frequencyHz.clamp(20.0, nyquist * 0.98).toDouble();
    final q = isGraphic ? _estimatedGraphicQ(band, _activeProfile) : band.q;
    final coefficients = _BiquadCoefficients.fromBand(
      frequency: frequency,
      sampleRate: sampleRate.toDouble(),
      gainDb: band.gainDb,
      q: q,
      filterType: band.filterType,
    );
    if (coefficients == null) return null;
    return _StereoFilterRuntime(
      channel: band.channel,
      biquad: _StereoBiquad(coefficients),
    );
  }

  double _estimatedGraphicQ(EqBand band, EqProfile profile) {
    final frequencies = profile.typedGeqBands.map((item) => item.frequencyHz).toList()..sort();
    final index = frequencies.indexWhere((value) => (value - band.frequencyHz).abs() < 0.001);
    if (index <= 0 || index >= frequencies.length - 1) {
      return 1.0;
    }
    final lower = frequencies[index - 1];
    final upper = frequencies[index + 1];
    final bandwidth = (upper - lower).abs();
    if (bandwidth <= 0) return 1.0;
    return (band.frequencyHz / bandwidth).clamp(0.4, 3.5).toDouble();
  }

  GeqMode _geqModeForBandCount(int count) {
    const map = <int, GeqMode>{
      5: GeqMode.bands5,
      10: GeqMode.bands10,
      15: GeqMode.bands15,
      31: GeqMode.bands31,
    };
    if (map.containsKey(count)) return map[count]!;
    return GeqMode.bands256Expert;
  }

  EqOutputDevice _deviceFromRegistryKey(String key) {
    final parts = key.split(':');
    if (parts.length < 2) return EqOutputDevice.unknown;
    if (parts.first == 'type') {
      final type = _enumByName(EqOutputDeviceType.values, parts[1], EqOutputDeviceType.unknown);
      return EqOutputDevice(id: 'default', type: type, name: type.name);
    }
    final type = _enumByName(EqOutputDeviceType.values, parts.first, EqOutputDeviceType.unknown);
    return EqOutputDevice(id: parts.sublist(1).join(':'), type: type);
  }
}

class _StereoFilterRuntime {
  _StereoFilterRuntime({
    required this.channel,
    required this.biquad,
  });

  final EqChannel channel;
  final _StereoBiquad biquad;

  (double, double) process(double left, double right) {
    switch (channel) {
      case EqChannel.stereo:
        return (biquad.processLeft(left), biquad.processRight(right));
      case EqChannel.left:
        return (biquad.processLeft(left), right);
      case EqChannel.right:
        return (left, biquad.processRight(right));
    }
  }
}

class _CompressorRuntime {
  double _gainDb = 0.0;

  void reset() {
    _gainDb = 0.0;
  }

  (double, double) process(
    double left,
    double right,
    EqCompressorSettings settings, {
    required int sampleRate,
  }) {
    final sample = math.max(left.abs(), right.abs()).clamp(1e-9, 1.0).toDouble();
    final inputDb = 20.0 * (math.log(sample) / math.ln10);
    final over = inputDb - settings.thresholdDb;
    var reductionDb = 0.0;

    if (settings.kneeDb > 0) {
      final halfKnee = settings.kneeDb / 2.0;
      if (over > -halfKnee && over < halfKnee) {
        final x = over + halfKnee;
        reductionDb = (1.0 - 1.0 / settings.ratio) * x * x / (2.0 * settings.kneeDb);
      } else if (over >= halfKnee) {
        reductionDb = (1.0 - 1.0 / settings.ratio) * over;
      }
    } else if (over > 0.0) {
      reductionDb = (1.0 - 1.0 / settings.ratio) * over;
    }

    final targetDb = -reductionDb + settings.makeupGainDb;
    final attackCoeff = math.exp(-1.0 / (sampleRate * (settings.attackMs / 1000.0)));
    final releaseCoeff = math.exp(-1.0 / (sampleRate * (settings.releaseMs / 1000.0)));
    final coeff = targetDb < _gainDb ? attackCoeff : releaseCoeff;
    _gainDb = (coeff * _gainDb) + ((1.0 - coeff) * targetDb);
    final gain = _dbToLinear(_gainDb);
    return (left * gain, right * gain);
  }
}

class _LimiterRuntime {
  double _envelope = 1.0;

  void reset() {
    _envelope = 1.0;
  }

  (double, double) process(
    double left,
    double right,
    EqLimiterSettings settings, {
    required int sampleRate,
  }) {
    final threshold = _dbToLinear(settings.thresholdDb);
    final peak = math.max(left.abs(), right.abs());
    final target = peak > threshold && peak > 1e-9 ? threshold / peak : 1.0;
    final releaseCoeff = math.exp(-1.0 / (sampleRate * (settings.releaseMs / 1000.0)));
    _envelope = target < _envelope
        ? target
        : (releaseCoeff * _envelope) + ((1.0 - releaseCoeff) * target);
    final shaped = _envelope;
    return (left * shaped, right * shaped);
  }
}

class _CrossfeedRuntime {
  _DelayLine _leftDelay = _DelayLine(1);
  _DelayLine _rightDelay = _DelayLine(1);
  int _delaySamples = 0;
  int _sampleRate = 48000;
  double _lpAlpha = 0.0;
  double _lpStateL = 0.0;
  double _lpStateR = 0.0;

  void prepare({required int sampleRate, required double delayMs}) {
    _sampleRate = sampleRate.clamp(8000, 384000).toInt();
    _delaySamples = (sampleRate * (delayMs / 1000.0)).round().clamp(0, sampleRate ~/ 10).toInt();
    final size = math.max(1, _delaySamples + 8).toInt();
    _leftDelay = _DelayLine(size);
    _rightDelay = _DelayLine(size);
    _lpStateL = 0.0;
    _lpStateR = 0.0;
    _lpAlpha = 0.0;
  }

  (double, double) process(
    double left,
    double right, {
    required EqCrossfeedMode mode,
    required double strength,
    required double lowpassHz,
  }) {
    final delayedRight = _leftDelay.pushAndRead(right, _delaySamples);
    final delayedLeft = _rightDelay.pushAndRead(left, _delaySamples);

    if (_lpAlpha <= 0) {
      _lpAlpha = _onePoleAlpha(lowpassHz, _sampleRate);
    }
    _lpStateL += _lpAlpha * (delayedRight - _lpStateL);
    _lpStateR += _lpAlpha * (delayedLeft - _lpStateR);

    final feedGain = strength * (mode == EqCrossfeedMode.binaural ? 0.35 : 0.25);
    final sign = mode == EqCrossfeedMode.binaural ? 1.0 : -1.0;
    final mixedLeft = left + sign * _lpStateL * feedGain;
    final mixedRight = right + sign * _lpStateR * feedGain;
    return (mixedLeft, mixedRight);
  }

  static double _onePoleAlpha(double cutoffHz, int sampleRate) {
    final clamped = cutoffHz.clamp(20.0, sampleRate / 2.0 - 1.0).toDouble();
    final x = 2 * math.pi * clamped / sampleRate;
    return x / (x + 1.0);
  }
}

class _DelayLine {
  _DelayLine(int size) : _buffer = Float64List(math.max(1, size).toInt());

  final Float64List _buffer;
  int _index = 0;

  double pushAndRead(double input, int delaySamples) {
    if (delaySamples <= 0) {
      _buffer[_index] = input;
      _index = (_index + 1) % _buffer.length;
      return input;
    }
    final readIndex = (_index - delaySamples) % _buffer.length;
    final delayed = _buffer[readIndex < 0 ? readIndex + _buffer.length : readIndex];
    _buffer[_index] = input;
    _index = (_index + 1) % _buffer.length;
    return delayed;
  }
}

class _StereoBiquad {
  _StereoBiquad(this._coeffs);

  final _BiquadCoefficients _coeffs;
  double _x1L = 0;
  double _x2L = 0;
  double _y1L = 0;
  double _y2L = 0;

  double _x1R = 0;
  double _x2R = 0;
  double _y1R = 0;
  double _y2R = 0;

  double processLeft(double input) {
    final output = (_coeffs.b0 * input) + (_coeffs.b1 * _x1L) + (_coeffs.b2 * _x2L) - (_coeffs.a1 * _y1L) - (_coeffs.a2 * _y2L);
    _x2L = _x1L;
    _x1L = input;
    _y2L = _y1L;
    _y1L = output;
    return output;
  }

  double processRight(double input) {
    final output = (_coeffs.b0 * input) + (_coeffs.b1 * _x1R) + (_coeffs.b2 * _x2R) - (_coeffs.a1 * _y1R) - (_coeffs.a2 * _y2R);
    _x2R = _x1R;
    _x1R = input;
    _y2R = _y1R;
    _y1R = output;
    return output;
  }
}

class _BiquadCoefficients {
  const _BiquadCoefficients({
    required this.b0,
    required this.b1,
    required this.b2,
    required this.a1,
    required this.a2,
  });

  final double b0;
  final double b1;
  final double b2;
  final double a1;
  final double a2;

  static _BiquadCoefficients? fromBand({
    required double frequency,
    required double sampleRate,
    required double gainDb,
    required double q,
    required EqFilterType filterType,
  }) {
    final w0 = 2.0 * math.pi * (frequency / sampleRate);
    final cosW0 = math.cos(w0);
    final sinW0 = math.sin(w0);
    final safeQ = q.clamp(0.1, 18.0).toDouble();
    final alpha = sinW0 / (2.0 * safeQ);
    final a = math.pow(10.0, gainDb / 40.0).toDouble();

    double b0;
    double b1;
    double b2;
    double a0;
    double a1;
    double a2;

    switch (filterType) {
      case EqFilterType.peaking:
        b0 = 1.0 + alpha * a;
        b1 = -2.0 * cosW0;
        b2 = 1.0 - alpha * a;
        a0 = 1.0 + alpha / a;
        a1 = -2.0 * cosW0;
        a2 = 1.0 - alpha / a;
        break;
      case EqFilterType.lowShelf:
        final sqrtA = math.sqrt(a);
        final beta = 2.0 * sqrtA * alpha;
        b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + beta);
        b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0);
        b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - beta);
        a0 = (a + 1.0) + (a - 1.0) * cosW0 + beta;
        a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0);
        a2 = (a + 1.0) + (a - 1.0) * cosW0 - beta;
        break;
      case EqFilterType.highShelf:
        final sqrtA = math.sqrt(a);
        final beta = 2.0 * sqrtA * alpha;
        b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + beta);
        b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0);
        b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - beta);
        a0 = (a + 1.0) - (a - 1.0) * cosW0 + beta;
        a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0);
        a2 = (a + 1.0) - (a - 1.0) * cosW0 - beta;
        break;
    }

    if (a0.abs() < 1e-12) return null;
    return _BiquadCoefficients(
      b0: b0 / a0,
      b1: b1 / a0,
      b2: b2 / a0,
      a1: a1 / a0,
      a2: a2 / a0,
    );
  }
}

extension on GeqMode {
  int get bandCount {
    switch (this) {
      case GeqMode.bands5:
        return 5;
      case GeqMode.bands10:
        return 10;
      case GeqMode.bands15:
        return 15;
      case GeqMode.bands31:
        return 31;
      case GeqMode.bands256Expert:
        return 256;
    }
  }
}

T _enumByName<T extends Enum>(Iterable<T> values, String? raw, T fallback) {
  if (raw == null || raw.isEmpty) return fallback;
  for (final value in values) {
    if (value.name == raw) return value;
  }
  return fallback;
}

double _asDouble(Object? value, {double fallback = 0.0}) {
  if (value is num) return value.toDouble();
  if (value is String) return double.tryParse(value) ?? fallback;
  return fallback;
}

int _asInt(Object? value, {int fallback = 0}) {
  if (value is int) return value;
  if (value is num) return value.toInt();
  if (value is String) return int.tryParse(value) ?? fallback;
  return fallback;
}

String _joinPath(List<String> segments) {
  final cleaned = <String>[];
  for (final segment in segments) {
    if (segment.isEmpty) continue;
    cleaned.add(segment);
  }
  if (cleaned.isEmpty) return '';
  var output = cleaned.first;
  for (var index = 1; index < cleaned.length; index++) {
    final left = output.endsWith(Platform.pathSeparator)
        ? output.substring(0, output.length - 1)
        : output;
    final right = cleaned[index].startsWith(Platform.pathSeparator)
        ? cleaned[index].substring(1)
        : cleaned[index];
    output = '$left${Platform.pathSeparator}$right';
  }
  return output;
}

double _dbToLinear(double db) => math.pow(10.0, db / 20.0).toDouble();

