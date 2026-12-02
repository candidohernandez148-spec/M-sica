import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'dart:math' as math;
import 'dart:typed_data';

import 'package:audio_service/audio_service.dart';
import 'package:flutter/services.dart';
import 'package:just_audio/just_audio.dart';
import 'eq_engine.dart';

enum DapProfile { hiby, fiio, ibasso, shanling }

class HiResAudioConfig {
  const HiResAudioConfig({
    this.replayGainEnabled = true,
    this.replayGainAlbumMode = false,
    this.volumeBoostDb = 0,
    this.skipSilenceEnabled = false,
    this.crossfadeDuration = Duration.zero,
    this.bitPerfectUsbAndroid14 = true,
    this.enable64BitDspPath = true,
    this.usbDacNativeOutput = true,
    this.dapProfiles = const {
      DapProfile.hiby,
      DapProfile.fiio,
      DapProfile.ibasso,
      DapProfile.shanling,
    },
  }) : assert(volumeBoostDb >= 0 && volumeBoostDb <= 12, 'volumeBoostDb must be 0..12 dB'),
       assert(
         !crossfadeDuration.isNegative &&
             crossfadeDuration <= const Duration(seconds: 10),
         'crossfade must be in range 0..10s',
       );

  final bool replayGainEnabled;
  final bool replayGainAlbumMode;
  final double volumeBoostDb;
  final bool skipSilenceEnabled;
  final Duration crossfadeDuration;
  final bool bitPerfectUsbAndroid14;
  final bool enable64BitDspPath;
  final bool usbDacNativeOutput;
  final Set<DapProfile> dapProfiles;

  HiResAudioConfig copyWith({
    bool? replayGainEnabled,
    bool? replayGainAlbumMode,
    double? volumeBoostDb,
    bool? skipSilenceEnabled,
    Duration? crossfadeDuration,
    bool? bitPerfectUsbAndroid14,
    bool? enable64BitDspPath,
    bool? usbDacNativeOutput,
    Set<DapProfile>? dapProfiles,
  }) {
    return HiResAudioConfig(
      replayGainEnabled: replayGainEnabled ?? this.replayGainEnabled,
      replayGainAlbumMode: replayGainAlbumMode ?? this.replayGainAlbumMode,
      volumeBoostDb: volumeBoostDb ?? this.volumeBoostDb,
      skipSilenceEnabled: skipSilenceEnabled ?? this.skipSilenceEnabled,
      crossfadeDuration: crossfadeDuration ?? this.crossfadeDuration,
      bitPerfectUsbAndroid14: bitPerfectUsbAndroid14 ?? this.bitPerfectUsbAndroid14,
      enable64BitDspPath: enable64BitDspPath ?? this.enable64BitDspPath,
      usbDacNativeOutput: usbDacNativeOutput ?? this.usbDacNativeOutput,
      dapProfiles: dapProfiles ?? this.dapProfiles,
    );
  }
}

class ReplayGainInfo {
  const ReplayGainInfo({
    this.trackGainDb = 0,
    this.albumGainDb = 0,
    this.peak = 1.0,
  });

  final double trackGainDb;
  final double albumGainDb;
  final double peak;

  double gainDb({required bool albumMode}) => albumMode ? albumGainDb : trackGainDb;
}

class PlaybackEnvironment {
  const PlaybackEnvironment({
    required this.isAndroid,
    required this.sdkInt,
    required this.manufacturer,
    required this.model,
    required this.isUsbOutput,
    required this.isBluetoothOutput,
    required this.outputDeviceId,
    required this.outputDeviceName,
  });

  final bool isAndroid;
  final int sdkInt;
  final String manufacturer;
  final String model;
  final bool isUsbOutput;
  final bool isBluetoothOutput;
  final String outputDeviceId;
  final String outputDeviceName;

  static const unknown = PlaybackEnvironment(
    isAndroid: false,
    sdkInt: 0,
    manufacturer: '',
    model: '',
    isUsbOutput: false,
    isBluetoothOutput: false,
    outputDeviceId: 'default',
    outputDeviceName: '',
  );

  static PlaybackEnvironment fromMap(Map<Object?, Object?> raw) {
    return PlaybackEnvironment(
      isAndroid: raw['isAndroid'] == true,
      sdkInt: (raw['sdkInt'] as num?)?.toInt() ?? 0,
      manufacturer: (raw['manufacturer'] as String?) ?? '',
      model: (raw['model'] as String?) ?? '',
      isUsbOutput: raw['isUsbOutput'] == true,
      isBluetoothOutput: raw['isBluetoothOutput'] == true,
      outputDeviceId: (raw['outputDeviceId'] as String?) ?? 'default',
      outputDeviceName: (raw['outputDeviceName'] as String?) ?? '',
    );
  }
}

class SupportedAudioFormats {
  static const Set<String> extensions = {
    'flac',
    'alac',
    'opus',
    'aac',
    'mp3',
    'm4a',
    'aiff',
    'aif',
    'wma',
    'mpc',
    'ape',
    'tta',
    'wv',
    'ogg',
    'vorbis',
    'dsf',
    'dff',
    'dsdiff',
  };

  static bool supports(Uri uri) => extensions.contains(_extension(uri));

  static bool isDsd(Uri uri) {
    final ext = _extension(uri);
    return ext == 'dsf' || ext == 'dff' || ext == 'dsdiff';
  }

  static String _extension(Uri uri) {
    final source = uri.path.toLowerCase();
    final index = source.lastIndexOf('.');
    if (index < 0 || index == source.length - 1) return '';
    return source.substring(index + 1);
  }
}

class ReplayGainTagReader {
  ReplayGainTagReader(this._channel);

  final MethodChannel _channel;

  Future<ReplayGainInfo?> read(Uri uri) async {
    try {
      final raw = await _channel.invokeMapMethod<String, dynamic>('readReplayGain', {
        'uri': uri.toString(),
      });
      if (raw == null) return null;
      return ReplayGainInfo(
        trackGainDb: (raw['trackGainDb'] as num?)?.toDouble() ?? 0,
        albumGainDb: (raw['albumGainDb'] as num?)?.toDouble() ?? 0,
        peak: (raw['peak'] as num?)?.toDouble() ?? 1.0,
      );
    } on MissingPluginException {
      return null;
    } on PlatformException {
      return null;
    }
  }
}

class DspContext {
  const DspContext({
    required this.replayGainDb,
    required this.volumeBoostDb,
  });

  final double replayGainDb;
  final double volumeBoostDb;
}

abstract class DspStage {
  String get id;

  bool get enabled;

  Float64List process(Float64List samples, DspContext context);
}

class ReplayGainStage implements DspStage {
  const ReplayGainStage({this.enabled = true});

  @override
  final bool enabled;

  @override
  String get id => 'replay_gain';

  @override
  Float64List process(Float64List samples, DspContext context) {
    if (!enabled || context.replayGainDb == 0) return samples;
    final gain = _dbToLinear(context.replayGainDb);
    for (var i = 0; i < samples.length; i++) {
      samples[i] *= gain;
    }
    return samples;
  }
}

class VolumeBoostStage implements DspStage {
  const VolumeBoostStage({this.enabled = true});

  @override
  final bool enabled;

  @override
  String get id => 'volume_boost';

  @override
  Float64List process(Float64List samples, DspContext context) {
    if (!enabled || context.volumeBoostDb <= 0) return samples;
    final gain = _dbToLinear(context.volumeBoostDb);
    for (var i = 0; i < samples.length; i++) {
      samples[i] *= gain;
    }
    return samples;
  }
}

class PeakLimiterStage implements DspStage {
  const PeakLimiterStage({this.enabled = true});

  @override
  final bool enabled;

  @override
  String get id => 'peak_limiter';

  @override
  Float64List process(Float64List samples, DspContext context) {
    if (!enabled) return samples;
    for (var i = 0; i < samples.length; i++) {
      final value = samples[i];
      if (value > 1.0) {
        samples[i] = 1.0;
      } else if (value < -1.0) {
        samples[i] = -1.0;
      }
    }
    return samples;
  }
}

class DspPipeline64 {
  DspPipeline64(List<DspStage> stages) : _stages = List<DspStage>.unmodifiable(stages);

  final List<DspStage> _stages;

  Float64List process(Float64List samples, DspContext context) {
    var output = samples;
    for (final stage in _stages) {
      if (!stage.enabled) continue;
      output = stage.process(output, context);
    }
    return output;
  }

  List<String> get stageIds => _stages.where((stage) => stage.enabled).map((stage) => stage.id).toList();
}

class HiResAudioHandler extends BaseAudioHandler with QueueHandler, SeekHandler {
  HiResAudioHandler({
    AudioPlayer? player,
    HiResAudioConfig config = const HiResAudioConfig(),
    MethodChannel? nativeChannel,
    ReplayGainTagReader? replayGainTagReader,
    EqEngine64? eqEngine,
    AutoEqRepository? autoEqRepository,
    File? eqProfilesCacheFile,
  }) : _player = player ?? AudioPlayer(),
       _config = config,
       _nativeChannel = nativeChannel ?? const MethodChannel('com.musicaplayer/audio_engine'),
       _replayGainTagReader = replayGainTagReader ??
           ReplayGainTagReader(const MethodChannel('com.musicaplayer/audio_tags')),
       _eqEngine = eqEngine ?? EqEngine64(),
       _autoEqRepository = autoEqRepository ?? AutoEqRepository(),
       _eqProfilesCacheFile = eqProfilesCacheFile ?? _defaultEqProfilesCacheFile(),
       _dspPipeline = DspPipeline64(const [
         ReplayGainStage(),
         VolumeBoostStage(),
         PeakLimiterStage(),
       ]);

  final AudioPlayer _player;
  final MethodChannel _nativeChannel;
  final ReplayGainTagReader _replayGainTagReader;
  final EqEngine64 _eqEngine;
  final AutoEqRepository _autoEqRepository;
  final File _eqProfilesCacheFile;
  final DspPipeline64 _dspPipeline;
  final List<MediaItem> _queueItems = <MediaItem>[];
  final Map<String, ReplayGainInfo> _gainCache = <String, ReplayGainInfo>{};
  final ConcatenatingAudioSource _playlist = ConcatenatingAudioSource(
    useLazyPreparation: false,
    children: <AudioSource>[],
  );
  final List<StreamSubscription<dynamic>> _subscriptions = <StreamSubscription<dynamic>>[];

  HiResAudioConfig _config;
  bool _dspBypassedForBitPerfect = false;
  PlaybackEnvironment _environment = PlaybackEnvironment.unknown;
  EqOutputDevice _activeOutputDevice = EqOutputDevice.unknown;

  Future<void> init() async {
    await _restoreEqProfilesCache();
    await _player.setSkipSilenceEnabled(_config.skipSilenceEnabled);
    await _player.setCrossfadeDuration(_config.crossfadeDuration);
    await _configureNativeOutputPath();
    await _applyEqPlaybackTransform();
    _bindPlayerStreams();
    _broadcastState();
  }

  Future<void> updateConfig(HiResAudioConfig value) async {
    _config = value;
    await _player.setSkipSilenceEnabled(value.skipSilenceEnabled);
    await _player.setCrossfadeDuration(value.crossfadeDuration);
    await _configureNativeOutputPath(current: mediaItem.valueOrNull);
    if (mediaItem.valueOrNull != null) {
      await _applyTrackGain(mediaItem.valueOrNull!);
    }
  }

  Float64List processPcm64(
    Float64List pcm,
    ReplayGainInfo replayGainInfo, {
    int sampleRate = 48000,
    int channelCount = 2,
  }) {
    if (!_config.enable64BitDspPath || _dspBypassedForBitPerfect) return pcm;
    final context = DspContext(
      replayGainDb: _config.replayGainEnabled
          ? replayGainInfo.gainDb(albumMode: _config.replayGainAlbumMode)
          : 0,
      volumeBoostDb: _config.volumeBoostDb,
    );
    final pipelineOutput = _dspPipeline.process(pcm, context);
    return _eqEngine.process(
      pipelineOutput,
      sampleRate: sampleRate,
      channelCount: channelCount,
    );
  }

  @override
  Future<void> addQueueItems(List<MediaItem> mediaItems) async {
    if (mediaItems.isEmpty()) return;
    final sources = mediaItems.map(_toAudioSource).toList();
    await _playlist.addAll(sources);
    _queueItems.addAll(mediaItems);
    queue.add(List<MediaItem>.unmodifiable(_queueItems));
    if (_player.audioSource == null) {
      await _player.setAudioSource(_playlist);
    }
  }

  @override
  Future<void> updateQueue(List<MediaItem> newQueue) async {
    await _player.stop();
    await _playlist.clear();
    _queueItems
      ..clear()
      ..addAll(newQueue);
    queue.add(List<MediaItem>.unmodifiable(_queueItems));
    if (newQueue.isEmpty) return;
    await _playlist.addAll(newQueue.map(_toAudioSource).toList());
    await _player.setAudioSource(_playlist);
  }

  @override
  Future<void> removeQueueItem(MediaItem item) async {
    final index = _queueItems.indexWhere((candidate) => candidate.id == item.id);
    if (index < 0) return;
    _queueItems.removeAt(index);
    await _playlist.removeAt(index);
    queue.add(List<MediaItem>.unmodifiable(_queueItems));
  }

  @override
  Future<void> play() => _player.play();

  @override
  Future<void> pause() => _player.pause();

  @override
  Future<void> stop() async {
    await _player.stop();
    await super.stop();
  }

  @override
  Future<void> seek(Duration position) => _player.seek(position);

  @override
  Future<void> skipToNext() => _player.seekToNext();

  @override
  Future<void> skipToPrevious() => _player.seekToPrevious();

  @override
  Future<void> skipToQueueItem(int index) => _player.seek(Duration.zero, index: index);

  @override
  Future<void> setSpeed(double speed) async {
    final clamped = speed.clamp(0.5, 3.0).toDouble();
    await _player.setSpeed(clamped);
    _eqEngine.setActiveProfile(_eqEngine.activeProfile.copyWith(speed: clamped));
    await _persistEqProfilesCache();
  }

  @override
  Future<dynamic> customAction(String name, [Map<String, dynamic>? extras]) async {
    if (name == 'setCrossfadeSeconds') {
      final seconds = (extras?['seconds'] as num?)?.toDouble() ?? 0;
      final clamped = seconds.clamp(0, 10).toDouble();
      await updateConfig(_config.copyWith(crossfadeDuration: Duration(milliseconds: (clamped * 1000).round())));
      return true;
    }
    if (name == 'setSkipSilence') {
      await updateConfig(_config.copyWith(skipSilenceEnabled: extras?['enabled'] == true));
      return true;
    }
    if (name == 'setVolumeBoostDb') {
      final boost = (extras?['db'] as num?)?.toDouble() ?? 0;
      await updateConfig(_config.copyWith(volumeBoostDb: boost.clamp(0, 12).toDouble()));
      return true;
    }
    if (name == 'setEqProfile') {
      final profileMap = (extras?['profile'] as Map?)?.cast<String, dynamic>();
      if (profileMap == null) return false;
      final profile = EqProfile.fromJson(profileMap);
      _eqEngine.setActiveProfile(profile);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqOutputDevice') {
      final deviceMap = (extras?['device'] as Map?)?.cast<String, dynamic>();
      if (deviceMap == null) return false;
      final device = EqOutputDevice.fromJson(deviceMap);
      _activeOutputDevice = device;
      _eqEngine.setActiveOutputDevice(device);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'bindEqProfileToDevice') {
      final profileMap = (extras?['profile'] as Map?)?.cast<String, dynamic>();
      final deviceMap = (extras?['device'] as Map?)?.cast<String, dynamic>();
      if (profileMap == null || deviceMap == null) return false;
      final profile = EqProfile.fromJson(profileMap);
      final device = EqOutputDevice.fromJson(deviceMap);
      _eqEngine.bindProfileToDevice(
        device,
        profile,
        bindByType: extras?['bindByType'] != false,
      );
      if (_activeOutputDevice.id == device.id && _activeOutputDevice.type == device.type) {
        _eqEngine.setActiveOutputDevice(device);
      }
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'importGraphicEq') {
      final text = extras?['text'] as String?;
      if (text == null || text.trim().isEmpty) return false;
      final preset = EqPresetParsers.parseGraphicEqText(
        text,
        presetName: (extras?['name'] as String?) ?? 'Imported GraphicEQ',
      );
      _eqEngine.applyPreset(preset);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'importApoEq') {
      final text = extras?['text'] as String?;
      if (text == null || text.trim().isEmpty) return false;
      final preset = EqPresetParsers.parseApoText(
        text,
        presetName: (extras?['name'] as String?) ?? 'Imported APO',
      );
      _eqEngine.applyPreset(preset);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'syncAutoEqDatabase') {
      final force = extras?['force'] == true;
      final snapshot = await _autoEqRepository.syncDatabase(force: force);
      return snapshot.toJson();
    }
    if (name == 'searchAutoEqProfiles') {
      final query = (extras?['query'] as String?) ?? '';
      final limit = (extras?['limit'] as num?)?.toInt() ?? 50;
      final entries = await _autoEqRepository.search(query, limit: limit);
      return entries.map((entry) => entry.toJson()).toList();
    }
    if (name == 'applyAutoEqProfile') {
      final id = (extras?['id'] as num?)?.toInt();
      if (id == null) return false;
      final preset = await _autoEqRepository.loadGraphicEqPreset(id);
      _eqEngine.applyPreset(preset);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqPreampDb') {
      final preamp = (extras?['db'] as num?)?.toDouble() ?? 0;
      final updated = _eqEngine.activeProfile.copyWith(preampDb: preamp);
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqCompressor') {
      final compressorMap = (extras?['compressor'] as Map?)?.cast<String, dynamic>();
      if (compressorMap == null) return false;
      final updated = _eqEngine.activeProfile.copyWith(
        compressor: EqCompressorSettings.fromJson(compressorMap),
      );
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqLimiter') {
      final limiterMap = (extras?['limiter'] as Map?)?.cast<String, dynamic>();
      if (limiterMap == null) return false;
      final updated = _eqEngine.activeProfile.copyWith(
        limiter: EqLimiterSettings.fromJson(limiterMap),
      );
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqCrossfeed') {
      final crossfeedMap = (extras?['crossfeed'] as Map?)?.cast<String, dynamic>();
      if (crossfeedMap == null) return false;
      final updated = _eqEngine.activeProfile.copyWith(
        crossfeed: EqCrossfeedSettings.fromJson(crossfeedMap),
      );
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqVirtualizer') {
      final virtualizerMap = (extras?['virtualizer'] as Map?)?.cast<String, dynamic>();
      if (virtualizerMap == null) return false;
      final updated = _eqEngine.activeProfile.copyWith(
        virtualizer: EqVirtualizerSettings.fromJson(virtualizerMap),
      );
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqBassBoost') {
      final bassBoostMap = (extras?['bassBoost'] as Map?)?.cast<String, dynamic>();
      if (bassBoostMap == null) return false;
      final updated = _eqEngine.activeProfile.copyWith(
        bassBoost: EqBassBoostSettings.fromJson(bassBoostMap),
      );
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqMono') {
      final mono = extras?['mono'] == true;
      final updated = _eqEngine.activeProfile.copyWith(mono: mono);
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'setEqSpeedPitch') {
      final speed = (extras?['speed'] as num?)?.toDouble() ?? _eqEngine.activeProfile.speed;
      final pitch = (extras?['pitchSemitones'] as num?)?.toDouble() ?? _eqEngine.activeProfile.pitchSemitones;
      final updated = _eqEngine.activeProfile.copyWith(speed: speed, pitchSemitones: pitch);
      _eqEngine.setActiveProfile(updated);
      await _onEqConfigurationChanged();
      return true;
    }
    if (name == 'exportEqState') {
      return _eqEngine.exportProfileState();
    }
    if (name == 'importEqState') {
      final stateMap = (extras?['state'] as Map?)?.cast<String, dynamic>();
      if (stateMap == null) return false;
      _eqEngine.importProfileState(stateMap);
      _activeOutputDevice = _eqEngine.profileRegistry.activeOutput;
      await _onEqConfigurationChanged();
      return true;
    }
    return super.customAction(name, extras);
  }

  Future<void> dispose() async {
    await _persistEqProfilesCache();
    for (final subscription in _subscriptions) {
      await subscription.cancel();
    }
    _subscriptions.clear();
    await _player.dispose();
  }

  void _bindPlayerStreams() {
    _subscriptions.add(_player.playbackEventStream.listen((_) => _broadcastState()));
    _subscriptions.add(_player.currentIndexStream.listen((index) async {
      if (index == null || index < 0 || index >= _queueItems.length) return;
      final current = _queueItems[index];
      mediaItem.add(current);
      await _configureNativeOutputPath(current: current);
      await _applyTrackGain(current);
    }));
    _subscriptions.add(_player.processingStateStream.listen((_) => _broadcastState()));
  }

  void _broadcastState() {
    playbackState.add(
      playbackState.value.copyWith(
        controls: <MediaControl>[
          MediaControl.skipToPrevious,
          if (_player.playing) MediaControl.pause else MediaControl.play,
          MediaControl.stop,
          MediaControl.skipToNext,
        ],
        systemActions: const <MediaAction>{
          MediaAction.seek,
          MediaAction.seekForward,
          MediaAction.seekBackward,
          MediaAction.setSpeed,
        },
        androidCompactActionIndices: const <int>[0, 1, 3],
        processingState: const <ProcessingState, AudioProcessingState>{
          ProcessingState.idle: AudioProcessingState.idle,
          ProcessingState.loading: AudioProcessingState.loading,
          ProcessingState.buffering: AudioProcessingState.buffering,
          ProcessingState.ready: AudioProcessingState.ready,
          ProcessingState.completed: AudioProcessingState.completed,
        }[_player.processingState]!,
        playing: _player.playing,
        updatePosition: _player.position,
        bufferedPosition: _player.bufferedPosition,
        speed: _player.speed,
        queueIndex: _player.currentIndex,
      ),
    );
  }

  AudioSource _toAudioSource(MediaItem item) {
    final uri = _mediaUri(item);
    if (uri == null) {
      throw UnsupportedError('MediaItem does not contain a valid URI: ${item.id}');
    }
    if (!SupportedAudioFormats.supports(uri)) {
      throw UnsupportedError('Formato no soportado por el motor Hi-Res/DSD: $uri');
    }
    return AudioSource.uri(uri, tag: item);
  }

  Uri? _mediaUri(MediaItem item) {
    final uriFromId = Uri.tryParse(item.id);
    if (uriFromId != null && uriFromId.scheme.isNotEmpty) return uriFromId;
    final raw = item.extras?['uri'];
    if (raw is String) return Uri.tryParse(raw);
    return null;
  }

  Future<void> _applyTrackGain(MediaItem item) async {
    final replayGain = await _loadReplayGain(item);
    final effectiveDb = _safePlayerGainDb(replayGain);
    final linear = _dbToLinear(effectiveDb);
    await _player.setVolume(linear.clamp(0.0, 1.0).toDouble());
    await _applyEqPlaybackTransform();

    await _invokeNative('configureDspPipeline', <String, dynamic>{
      'enabled': _config.enable64BitDspPath && !_dspBypassedForBitPerfect,
      'precisionBits': 64,
      'stageIds': <String>[..._dspPipeline.stageIds, ..._eqEngine.stageIds],
      'replayGainDb': _config.replayGainEnabled
          ? replayGain.gainDb(albumMode: _config.replayGainAlbumMode)
          : 0,
      'volumeBoostDb': _config.volumeBoostDb,
      'limiterEnabled': true,
      'eqProfile': _eqEngine.activeProfile.toJson(),
      'playbackTransform': _eqEngine.playbackTransform.toJson(),
    });
  }

  Future<ReplayGainInfo> _loadReplayGain(MediaItem item) async {
    final cacheKey = item.id;
    final cached = _gainCache[cacheKey];
    if (cached != null) return cached;

    final extraTrack = (item.extras?['replayGainTrackDb'] as num?)?.toDouble();
    final extraAlbum = (item.extras?['replayGainAlbumDb'] as num?)?.toDouble();
    final extraPeak = (item.extras?['replayGainPeak'] as num?)?.toDouble();
    if (extraTrack != null || extraAlbum != null || extraPeak != null) {
      final fromExtras = ReplayGainInfo(
        trackGainDb: extraTrack ?? 0,
        albumGainDb: extraAlbum ?? extraTrack ?? 0,
        peak: (extraPeak ?? 1.0).clamp(0.01, 10.0).toDouble(),
      );
      _gainCache[cacheKey] = fromExtras;
      return fromExtras;
    }

    final uri = _mediaUri(item);
    if (uri == null) {
      const empty = ReplayGainInfo();
      _gainCache[cacheKey] = empty;
      return empty;
    }
    final fromTags = await _replayGainTagReader.read(uri) ?? const ReplayGainInfo();
    _gainCache[cacheKey] = fromTags;
    return fromTags;
  }

  Future<void> _configureNativeOutputPath({MediaItem? current}) async {
    _environment = await _readPlaybackEnvironment();
    final isAndroid14Plus = _environment.isAndroid && _environment.sdkInt >= 34;
    final bitPerfect = _config.bitPerfectUsbAndroid14 &&
        isAndroid14Plus &&
        _environment.isUsbOutput;
    _dspBypassedForBitPerfect = bitPerfect;

    final currentUri = current == null ? null : _mediaUri(current);
    final dsdNative = currentUri != null && SupportedAudioFormats.isDsd(currentUri);
    final dapProfile = _resolveDapProfile(_environment);
    _activeOutputDevice = _resolveEqOutputDevice(_environment);
    _eqEngine.setActiveOutputDevice(_activeOutputDevice);
    await _applyEqPlaybackTransform();

    await _invokeNative('configureOutputPath', <String, dynamic>{
      'bitPerfectUsb': bitPerfect,
      'disableDsp': bitPerfect,
      'enable64BitDsp': _config.enable64BitDspPath && !bitPerfect,
      'usbDacNativeOutput': _config.usbDacNativeOutput,
      'nativeDsd': dsdNative,
      'activeDapProfile': dapProfile?.name,
      'supportedDapProfiles': _config.dapProfiles.map((profile) => profile.name).toList(),
      'activeEqOutput': _activeOutputDevice.toJson(),
      'activeEqProfile': _eqEngine.activeProfile.toJson(),
    });
  }

  Future<PlaybackEnvironment> _readPlaybackEnvironment() async {
    if (!Platform.isAndroid) return PlaybackEnvironment.unknown;
    try {
      final raw = await _nativeChannel.invokeMapMethod<Object?, Object?>('getPlaybackEnvironment');
      if (raw == null) return PlaybackEnvironment.unknown;
      return PlaybackEnvironment.fromMap(raw);
    } on MissingPluginException {
      return PlaybackEnvironment.unknown;
    } on PlatformException {
      return PlaybackEnvironment.unknown;
    }
  }

  DapProfile? _resolveDapProfile(PlaybackEnvironment environment) {
    final vendor = environment.manufacturer.toLowerCase();
    final model = environment.model.toLowerCase();
    final profiles = <DapProfile, List<String>>{
      DapProfile.hiby: <String>['hiby'],
      DapProfile.fiio: <String>['fiio'],
      DapProfile.ibasso: <String>['ibasso'],
      DapProfile.shanling: <String>['shanling'],
    };
    for (final entry in profiles.entries) {
      if (!_config.dapProfiles.contains(entry.key)) continue;
      if (entry.value.any((token) => vendor.contains(token) || model.contains(token))) {
        return entry.key;
      }
    }
    return null;
  }

  EqOutputDevice _resolveEqOutputDevice(PlaybackEnvironment environment) {
    final type = environment.isUsbOutput
        ? EqOutputDeviceType.usb
        : environment.isBluetoothOutput
        ? EqOutputDeviceType.bluetooth
        : EqOutputDeviceType.speakers;
    final fallbackId = type == EqOutputDeviceType.usb
        ? 'usb'
        : type == EqOutputDeviceType.bluetooth
        ? 'bluetooth'
        : 'speaker';
    return EqOutputDevice(
      id: environment.outputDeviceId.isEmpty ? fallbackId : environment.outputDeviceId,
      type: type,
      name: environment.outputDeviceName,
    );
  }

  Future<void> _onEqConfigurationChanged() async {
    await _persistEqProfilesCache();
    if (mediaItem.valueOrNull != null) {
      await _applyTrackGain(mediaItem.valueOrNull!);
    } else {
      await _applyEqPlaybackTransform();
    }
  }

  Future<void> _applyEqPlaybackTransform() async {
    final transform = _eqEngine.playbackTransform;
    await _player.setSpeed(transform.speed);
    await _invokeNative('configurePitch', <String, dynamic>{
      'pitchSemitones': transform.pitchSemitones,
      'pitchFactor': transform.pitchFactor,
    });
  }

  Future<void> _persistEqProfilesCache() async {
    try {
      await _eqProfilesCacheFile.parent.create(recursive: true);
      final payload = jsonEncode(_eqEngine.exportProfileState());
      await _eqProfilesCacheFile.writeAsString(payload, flush: true);
    } on FileSystemException {
      // Best-effort cache for EQ profiles.
    } on JsonUnsupportedObjectError {
      // Best-effort cache for EQ profiles.
    }
  }

  Future<void> _restoreEqProfilesCache() async {
    try {
      if (!await _eqProfilesCacheFile.exists()) return;
      final raw = await _eqProfilesCacheFile.readAsString();
      if (raw.trim().isEmpty) return;
      final decoded = jsonDecode(raw);
      if (decoded is! Map) return;
      _eqEngine.importProfileState(decoded.cast<String, dynamic>());
      _activeOutputDevice = _eqEngine.profileRegistry.activeOutput;
    } on FileSystemException {
      // Optional persisted cache.
    } on FormatException {
      // Optional persisted cache.
    }
  }

  Future<void> _invokeNative(String method, Map<String, dynamic> arguments) async {
    try {
      await _nativeChannel.invokeMethod<void>(method, arguments);
    } on MissingPluginException {
      // Optional native integration.
    } on PlatformException {
      // Optional native integration.
    }
  }

  double _safePlayerGainDb(ReplayGainInfo replayGain) {
    var requestedDb = 0.0;
    if (_config.replayGainEnabled) {
      requestedDb += replayGain.gainDb(albumMode: _config.replayGainAlbumMode);
    }
    requestedDb = math.min(requestedDb, 0.0);

    final peak = replayGain.peak <= 0 ? 1.0 : replayGain.peak;
    final noClipHeadroomDb = -20.0 * (math.log(peak) / math.ln10);
    return math.min(requestedDb, noClipHeadroomDb);
  }
}

double _dbToLinear(double db) => math.pow(10.0, db / 20.0).toDouble();

File _defaultEqProfilesCacheFile() => File(
  '${Directory.systemTemp.path}${Platform.pathSeparator}musica_eq_profiles.json',
);
