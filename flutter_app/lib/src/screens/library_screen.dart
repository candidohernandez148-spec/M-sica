import 'dart:io';
import 'package:flutter/material.dart';
import '../models/track.dart';
import '../data/library_database.dart';
import 'collection_detail_screen.dart';

class LibraryScreen extends StatefulWidget {
  const LibraryScreen({super.key, required this.tracks, this.scanningLibrary = false, required this.favorites, required this.initialFilter,
    required this.playlists, this.recentUris = const <String>[], required this.onPlay, this.onPlayQueue, required this.onChooseFolder, this.onAddToQueue, this.onFilterChanged,
    required this.onFavorite, required this.onCreatePlaylist, required this.onAddToPlaylist, required this.onPlayPlaylist, required this.onLoadArtwork, this.onRenamePlaylist, this.onDeletePlaylist, this.onRemoveFromPlaylist, this.onMoveInPlaylist});
  final List<MusicTrack> tracks;
  final bool scanningLibrary;
  final Set<String> favorites;
  final String initialFilter;
  final Map<String, List<String>> playlists;
  final List<String> recentUris;
  final ValueChanged<MusicTrack> onPlay;
  final void Function(List<MusicTrack>, int)? onPlayQueue;
  final ValueChanged<MusicTrack>? onAddToQueue;
  final ValueChanged<String>? onFilterChanged;
  final VoidCallback onChooseFolder;
  final ValueChanged<MusicTrack> onFavorite;
  final ValueChanged<String> onCreatePlaylist;
  final void Function(String, MusicTrack) onAddToPlaylist;
  final ValueChanged<List<MusicTrack>> onPlayPlaylist;
  final Future<String?> Function(String uri) onLoadArtwork;
  final void Function(String oldName, String newName)? onRenamePlaylist;
  final ValueChanged<String>? onDeletePlaylist;
  final void Function(String playlistName, MusicTrack track)? onRemoveFromPlaylist;
  final void Function(String playlistName, MusicTrack track, int offset)? onMoveInPlaylist;
  @override State<LibraryScreen> createState() => _LibraryScreenState();
}

class _LibraryScreenState extends State<LibraryScreen> {
  late String filter;
  Future<List<LibraryCollection>>? collectionFuture;
  final ScrollController _libraryScrollController = ScrollController();
  List<MusicTrack> pagedTracks = <MusicTrack>[];
  int _pageOffset = 0;
  int _pageGeneration = 0;
  bool _loadingPage = false;
  bool _hasMorePages = true;
  final Set<String> _expandedPlaylistNames = <String>{};

  bool get _usesPagedQuery => const ['Todo', 'FLAC', 'MP3'].contains(filter);

  @override void initState() {
    super.initState();
    filter = widget.initialFilter;
    _updateCollectionFuture(filter);
    _libraryScrollController.addListener(_onLibraryScroll);
    if (_usesPagedQuery) _seedInitialPageOrLoad();
  }

  void _seedInitialPageOrLoad() {
    // Seed from the same complete, database-ordered snapshot used by the shell.
    // Apply the format filter before calculating the page offset; otherwise
    // a mixed-format first page can skip FLAC/MP3 rows in the next SQL page.
    if (widget.tracks.isEmpty) {
      if (widget.scanningLibrary) {
        pagedTracks = <MusicTrack>[];
        _pageOffset = 0;
        _hasMorePages = false;
        return;
      }
      _loadLibraryPage(reset: true);
      return;
    }
    final source = filter == 'FLAC'
        ? widget.tracks.where((track) => track.format.toLowerCase() == 'flac')
        : filter == 'MP3'
            ? widget.tracks.where((track) => track.format.toLowerCase() == 'mp3')
            : widget.tracks;
    final firstPage = source.take(200).toList(growable: false);
    pagedTracks = firstPage;
    _pageOffset = firstPage.length;
    _hasMorePages = source.length > firstPage.length;
  }

  @override void dispose() {
    _libraryScrollController
      ..removeListener(_onLibraryScroll)
      ..dispose();
    super.dispose();
  }

  void _onLibraryScroll() {
    if (_usesPagedQuery &&
        _libraryScrollController.hasClients &&
        _libraryScrollController.position.extentAfter < 420) {
      _loadLibraryPage();
    }
  }

  Future<void> _loadLibraryPage({bool reset = false}) async {
    if (!reset && (_loadingPage || !_hasMorePages)) return;
    if (reset) _pageGeneration++;
    final generation = _pageGeneration;
    final offset = reset ? 0 : _pageOffset;
    final selectedFilter = filter;
    setState(() {
      _loadingPage = true;
      if (reset) {
        pagedTracks = <MusicTrack>[];
        _pageOffset = 0;
        _hasMorePages = true;
      }
    });
    try {
      final rows = await LibraryDatabase.instance.getTracksPage(
        offset: offset,
        limit: 200,
        format: selectedFilter == 'FLAC'
            ? 'flac'
            : selectedFilter == 'MP3' ? 'mp3' : null,
      );
      if (!mounted || generation != _pageGeneration || selectedFilter != filter) return;
      setState(() {
        if (reset) {
          pagedTracks = rows;
        } else {
          pagedTracks = [...pagedTracks, ...rows];
        }
        _pageOffset = offset + rows.length;
        _hasMorePages = rows.length == 200;
      });
    } catch (_) {
      // Keep the last visible page if a temporary database read fails.
    } finally {
      if (mounted && generation == _pageGeneration) {
        setState(() => _loadingPage = false);
      }
    }
  }
  @override void didUpdateWidget(covariant LibraryScreen oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.initialFilter != widget.initialFilter) {
      filter = widget.initialFilter;
      _updateCollectionFuture(filter);
      if (_usesPagedQuery) _seedInitialPageOrLoad();
    } else if (!identical(oldWidget.tracks, widget.tracks)) {
      if (_usesPagedQuery) _seedInitialPageOrLoad();
      if (const ['Álbumes', 'Artistas', 'Géneros'].contains(filter)) {
        _updateCollectionFuture(filter);
      }
    }
  }

  void _updateCollectionFuture(String value) {
    collectionFuture = const ['Álbumes', 'Artistas', 'Géneros'].contains(value)
        ? LibraryDatabase.instance.loadCollections(value)
        : null;
  }

  void _selectFilter(String value) {
    setState(() => filter = value);
    widget.onFilterChanged?.call(value);
    _updateCollectionFuture(value);
    if (_usesPagedQuery) _loadLibraryPage(reset: true);
  }
  final filters = const ['Todo', 'Favoritos', 'Recientes', 'Listas', 'Álbumes', 'Artistas', 'Géneros', 'FLAC', 'MP3'];

  Future<void> _createPlaylist() async {
    final controller = TextEditingController();
    final name = await showDialog<String>(context: context, builder: (context) => AlertDialog(
      title: const Text('Nueva lista'), content: TextField(controller: controller, autofocus: true,
        decoration: const InputDecoration(hintText: 'Nombre de la lista'), textCapitalization: TextCapitalization.sentences),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancelar')),
        FilledButton(onPressed: () => Navigator.pop(context, controller.text), child: const Text('Crear')),
      ],
    ));
    controller.dispose();
    if (name != null && name.trim().isNotEmpty) widget.onCreatePlaylist(name);
  }

  @override Widget build(BuildContext context) {
    final compactWidth = MediaQuery.sizeOf(context).width < 380;
    final favoriteTracks = widget.tracks.where((t) => widget.favorites.contains(t.uri)).toList();
    final tracksByUri = <String, MusicTrack>{for (final track in widget.tracks) track.uri: track};
    final recentTracks = widget.recentUris.map((uri) => tracksByUri[uri]).whereType<MusicTrack>().toList();
    // Keep the complete catalog separate from the first page rendered by
    // the list. "Play all" and format counts must never use pagedTracks.
    final allFilteredTracks = filter == 'FLAC'
        ? widget.tracks.where((track) => track.format.toLowerCase() == 'flac').toList(growable: false)
        : filter == 'MP3'
            ? widget.tracks.where((track) => track.format.toLowerCase() == 'mp3').toList(growable: false)
            : widget.tracks;
    final visible = _usesPagedQuery ? pagedTracks
        : filter == 'Favoritos' ? favoriteTracks
        : filter == 'Recientes' ? recentTracks
        : widget.tracks;
    final playbackSelection = _usesPagedQuery ? allFilteredTracks : visible;
    final libraryEmpty = widget.tracks.isEmpty && pagedTracks.isEmpty && !_loadingPage;
    return Column(children: [
      Padding(padding: EdgeInsets.fromLTRB(compactWidth ? 16 : 18, 16, 12, 8), child: Row(children: [
        const Expanded(child: Text('Tu biblioteca', style: TextStyle(fontSize: 23, fontWeight: FontWeight.bold))),
        if (filter == 'Todo' || filter == 'Favoritos' || filter == 'Recientes' || filter == 'FLAC' || filter == 'MP3')
          IconButton(
            tooltip: filter == 'Favoritos' ? 'Reproducir favoritos' : filter == 'Recientes' ? 'Reproducir recientes' : filter == 'FLAC' ? 'Reproducir todos los FLAC' : filter == 'MP3' ? 'Reproducir todos los MP3' : 'Reproducir toda la biblioteca',
            onPressed: playbackSelection.isEmpty ? null : () => widget.onPlayPlaylist(playbackSelection),
            icon: const Icon(Icons.play_arrow_rounded),
          ),
        if (filter == 'Listas') IconButton(tooltip: 'Crear lista', onPressed: _createPlaylist, icon: const Icon(Icons.add)),
        IconButton(tooltip: 'Cambiar carpeta', onPressed: widget.onChooseFolder, icon: const Icon(Icons.create_new_folder_outlined)),
      ])),
      SizedBox(height: 48, child: ListView.separated(scrollDirection: Axis.horizontal, padding: EdgeInsets.symmetric(horizontal: compactWidth ? 14 : 16),
        itemCount: filters.length, separatorBuilder: (_, __) => const SizedBox(width: 8),
        itemBuilder: (_, i) => ChoiceChip(label: Text(filters[i]), selected: filter == filters[i],
          onSelected: (_) => _selectFilter(filters[i])))),
      Align(alignment: Alignment.centerLeft, child: Padding(padding: const EdgeInsets.symmetric(horizontal: 18, vertical: 8),
        child: Text(filter == 'Favoritos' ? '${visible.length} favoritos' : filter == 'Recientes' ? '${visible.length} recientes' : filter == 'Listas'
          ? '${widget.playlists.length} listas locales' : filter == 'FLAC' || filter == 'MP3'
            ? '${allFilteredTracks.length} canciones · ${filter}' : '${widget.tracks.length} canciones · Local',
          style: Theme.of(context).textTheme.labelLarge))),
      Expanded(child: libraryEmpty ? Center(child: Column(mainAxisSize: MainAxisSize.min, children: [
        Icon(widget.scanningLibrary ? Icons.sync_rounded : Icons.folder_open, size: 44), const SizedBox(height: 12),
        Text(widget.scanningLibrary ? 'Buscando canciones…' : 'No hay canciones todavía'),
        Text(widget.scanningLibrary
          ? 'Estamos leyendo la carpeta seleccionada. No cierres la aplicación.'
          : 'Elige la carpeta de música o tarjeta SD.', textAlign: TextAlign.center),
        if (widget.scanningLibrary) const Padding(
          padding: EdgeInsets.only(top: 14, left: 36, right: 36),
          child: LinearProgressIndicator(minHeight: 2),
        ) else FilledButton.icon(onPressed: widget.onChooseFolder, icon: const Icon(Icons.folder), label: const Text('Elegir carpeta')),
      ])) : filter == 'Listas' ? _playlistList()
        : filter == 'Álbumes' || filter == 'Artistas' || filter == 'Géneros'
          ? _collectionList()

          : visible.isEmpty
              ? Center(
                  child: _loadingPage && _usesPagedQuery
                      ? const CircularProgressIndicator()
                      : Text(filter == 'Favoritos'
                          ? 'Aún no tienes favoritos'
                          : filter == 'Recientes'
                              ? 'Aún no hay reproducciones recientes'
                              : 'No hay canciones'),
                )
          : ListView.builder(
              controller: _usesPagedQuery ? _libraryScrollController : null,
              itemCount: visible.length + (_usesPagedQuery && (_hasMorePages || _loadingPage) ? 1 : 0),
              itemBuilder: (_, i) {
                if (i >= visible.length) {
                  return const Padding(
                    padding: EdgeInsets.symmetric(vertical: 18),
                    child: Center(child: SizedBox(
                      width: 22, height: 22,
                      child: CircularProgressIndicator(strokeWidth: 2),
                    )),
                  );
                }
                final selectedTrack = visible[i];
                final queueIndex = playbackSelection.indexWhere(
                  (track) => track.uri == selectedTrack.uri,
                );
                // The list is paginated for rendering only. Playback must use
                // the complete selected library/filter, never the current
                // 200-row viewport page.
                return _trackTile(
                  selectedTrack,
                  queue: queueIndex >= 0 ? playbackSelection : null,
                  index: queueIndex >= 0 ? queueIndex : 0,
                );
              },
            )),
    ]);
  }

  Widget _collectionList() {
    return FutureBuilder<List<LibraryCollection>>(
      future: collectionFuture,
      builder: (context, snapshot) {
        if (snapshot.connectionState == ConnectionState.waiting) {
          return const Center(child: CircularProgressIndicator());
        }
        if (snapshot.hasError) {
          return Center(child: Text('No se pudieron cargar las colecciones'));
        }
        final collections = snapshot.data ?? const <LibraryCollection>[];
        if (collections.isEmpty) {
          return Center(child: Text(filter == 'Álbumes'
              ? 'Aún no hay álbumes locales'
              : filter == 'Artistas' ? 'Aún no hay artistas locales'
              : 'Aún no hay géneros locales'));
        }
        final isAlbum = filter == 'Álbumes';
        final isArtist = filter == 'Artistas';
        return ListView.builder(
          itemCount: collections.length,
          itemBuilder: (context, index) {
            final collection = collections[index];
            final collectionTracks = collection.tracks;
            return ListTile(
              contentPadding: const EdgeInsets.symmetric(horizontal: 16, vertical: 5),
              leading: _CollectionArtwork(
                uri: collectionTracks.first.uri,
                isArtist: isArtist,
                size: 52,
                onLoadArtwork: widget.onLoadArtwork,
                fallbackIcon: isArtist ? Icons.person : isAlbum ? Icons.album : Icons.library_music,
              ),
              title: Text(collection.title.isEmpty ? 'Sin clasificar' : collection.title,
                maxLines: 1, overflow: TextOverflow.ellipsis),
              subtitle: Text('${collectionTracks.length} canciones' +
                (isAlbum && collection.artist.isNotEmpty ? ' · ${collection.artist}' : '')),
              trailing: const Icon(Icons.chevron_right),
              onTap: () => Navigator.of(context).push(MaterialPageRoute<void>(
                builder: (_) => CollectionDetailScreen(
                  title: collection.title.isEmpty ? 'Sin clasificar' : collection.title,
                  tracks: collectionTracks,
                  isArtist: isArtist,
                  isGenre: filter == 'Géneros',
                  onPlay: widget.onPlayPlaylist,
                  onPlayTrack: widget.onPlay,
                  onLoadArtwork: widget.onLoadArtwork,
                ),
              )),
            );
          },
        );
      },
    );
  }

  Widget _playlistList() {
    if (widget.playlists.isEmpty) return Center(child: Column(mainAxisSize: MainAxisSize.min, children: [
      const Icon(Icons.queue_music, size: 44), const SizedBox(height: 10),
      const Text('Crea tus listas locales'), const Text('Organiza canciones sin subirlas a Internet.'),
      FilledButton.icon(onPressed: _createPlaylist, icon: const Icon(Icons.add), label: const Text('Nueva lista')),
    ]));
    final tracksByUri = <String, MusicTrack>{
      for (final track in widget.tracks) track.uri: track,
    };
    return ListView(
      children: widget.playlists.entries.map((entry) {
        // Playlist order is user-defined and must not be replaced by the
        // alphabetical order of the library snapshot.
        final tracks = entry.value
            .map((uri) => tracksByUri[uri])
            .whereType<MusicTrack>()
            .toList(growable: false);
        final expanded = _expandedPlaylistNames.contains(entry.key);
        return Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            ListTile(
              leading: tracks.isEmpty
                  ? const SizedBox(width: 52, height: 52, child: ColoredBox(color: Color(0xFF292B34), child: Icon(Icons.queue_music_rounded, color: Color(0xFFB6A0E8))))
                  : _CollectionArtwork(uri: tracks.first.uri, isArtist: false, size: 52, onLoadArtwork: widget.onLoadArtwork, fallbackIcon: Icons.queue_music_rounded),
              title: Text(entry.key),
              subtitle: Text('${tracks.length} canciones'),
              onTap: () {
                setState(() {
                  if (expanded) {
                    _expandedPlaylistNames.remove(entry.key);
                  } else {
                    _expandedPlaylistNames.add(entry.key);
                  }
                });
              },
              trailing: Row(mainAxisSize: MainAxisSize.min, children: [
                IconButton(
                  tooltip: 'Reproducir lista',
                  icon: const Icon(Icons.play_arrow),
                  onPressed: tracks.isEmpty ? null : () => widget.onPlayPlaylist(tracks),
                ),
                PopupMenuButton<String>(
                  tooltip: 'Opciones de lista',
                  onSelected: (action) {
                    if (action == 'rename') _renamePlaylist(entry.key);
                    if (action == 'delete') _deletePlaylist(entry.key);
                  },
                  itemBuilder: (_) => const [
                    PopupMenuItem(value: 'rename', child: ListTile(dense: true, leading: Icon(Icons.edit_outlined), title: Text('Cambiar nombre'))),
                    PopupMenuItem(value: 'delete', child: ListTile(dense: true, leading: Icon(Icons.delete_outline), title: Text('Eliminar lista'))),
                  ],
                ),
                IconButton(
                  tooltip: expanded ? 'Contraer lista' : 'Expandir lista',
                  icon: Icon(expanded ? Icons.expand_less : Icons.expand_more),
                  onPressed: () {
                    setState(() {
                      if (expanded) {
                        _expandedPlaylistNames.remove(entry.key);
                      } else {
                        _expandedPlaylistNames.add(entry.key);
                      }
                    });
                  },
                ),
              ]),
            ),
            if (expanded) ...[
              ...tracks.asMap().entries.map((item) => _trackTile(
                item.value, playlistName: entry.key, queue: tracks, index: item.key,
              )),
              if (widget.tracks.isNotEmpty) Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: TextButton.icon(
                  onPressed: () => _chooseTrackForPlaylist(entry.key),
                  icon: const Icon(Icons.add),
                  label: const Text('Añadir canciones'),
                ),
              ),
            ],
          ],
        );
      }).toList(),
    );
  }

  Future<void> _renamePlaylist(String oldName) async {
    final controller = TextEditingController(text: oldName);
    final name = await showDialog<String>(context: context, builder: (context) => AlertDialog(
      title: const Text('Cambiar nombre de lista'),
      content: TextField(controller: controller, autofocus: true, textCapitalization: TextCapitalization.sentences),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context), child: const Text('Cancelar')),
        FilledButton(onPressed: () => Navigator.pop(context, controller.text), child: const Text('Guardar')),
      ],
    ));
    controller.dispose();
    final clean = name?.trim() ?? '';
    if (clean.isNotEmpty && clean != oldName) widget.onRenamePlaylist?.call(oldName, clean);
  }

  Future<void> _deletePlaylist(String name) async {
    final confirmed = await showDialog<bool>(context: context, builder: (context) => AlertDialog(
      title: const Text('Eliminar lista'),
      content: Text('¿Quieres eliminar "$name"? Las canciones originales no se borrarán.'),
      actions: [
        TextButton(onPressed: () => Navigator.pop(context, false), child: const Text('Cancelar')),
        FilledButton(onPressed: () => Navigator.pop(context, true), child: const Text('Eliminar')),
      ],
    ));
    if (confirmed == true) widget.onDeletePlaylist?.call(name);
  }

  Future<void> _chooseTrackForPlaylist(String playlist) async {
    final selected = await showModalBottomSheet<MusicTrack>(context: context, isScrollControlled: true,
      builder: (context) => SafeArea(child: SizedBox(height: MediaQuery.sizeOf(context).height * .7,
        child: ListView(padding: const EdgeInsets.all(12), children: [
          const ListTile(title: Text('Añadir canción', style: TextStyle(fontWeight: FontWeight.bold))),
          ...widget.tracks.where((t) => !(widget.playlists[playlist] ?? []).contains(t.uri))
            .map((t) => ListTile(title: Text(t.title), subtitle: Text(t.artist),
              leading: const Icon(Icons.music_note), onTap: () => Navigator.pop(context, t))),
        ]))));
    if (selected != null) widget.onAddToPlaylist(playlist, selected);
  }

  Future<void> _showPlaylistTrackMenu(
    BuildContext buttonContext, {
    required String playlistName,
    required MusicTrack track,
    required int trackPosition,
    required List<String> playlistUris,
  }) async {
    final buttonBox = buttonContext.findRenderObject()! as RenderBox;
    final overlayBox = Overlay.of(buttonContext).context.findRenderObject()! as RenderBox;
    final topLeft = buttonBox.localToGlobal(Offset.zero, ancestor: overlayBox);
    final bottomRight = buttonBox.localToGlobal(
      buttonBox.size.bottomRight(Offset.zero),
      ancestor: overlayBox,
    );
    final selected = await showMenu<String>(
      context: buttonContext,
      position: RelativeRect.fromRect(
        Rect.fromPoints(topLeft, bottomRight),
        Offset.zero & overlayBox.size,
      ),
      items: [
        if (widget.onAddToQueue != null)
          const PopupMenuItem(
            value: 'queue',
            child: ListTile(dense: true, leading: Icon(Icons.queue_music), title: Text('Añadir a la cola')),
          ),
        if (trackPosition > 0)
          const PopupMenuItem(
            value: 'up',
            child: ListTile(dense: true, leading: Icon(Icons.arrow_upward), title: Text('Mover arriba')),
          ),
        if (trackPosition >= 0 && trackPosition < playlistUris.length - 1)
          const PopupMenuItem(
            value: 'down',
            child: ListTile(dense: true, leading: Icon(Icons.arrow_downward), title: Text('Mover abajo')),
          ),
        const PopupMenuItem(
          value: 'remove',
          child: ListTile(dense: true, leading: Icon(Icons.playlist_remove), title: Text('Quitar de esta lista')),
        ),
        ...widget.playlists.keys
            .where((name) => name != playlistName)
            .map((name) => PopupMenuItem(
                  value: 'add:$name',
                  child: Text('Añadir a $name'),
                )),
      ],
    );
    if (!mounted || selected == null) return;
    if (selected == 'queue') widget.onAddToQueue?.call(track);
    if (selected == 'remove') widget.onRemoveFromPlaylist?.call(playlistName, track);
    if (selected == 'up') widget.onMoveInPlaylist?.call(playlistName, track, -1);
    if (selected == 'down') widget.onMoveInPlaylist?.call(playlistName, track, 1);
    if (selected.startsWith('add:')) {
      widget.onAddToPlaylist(selected.substring(4), track);
    }
  }

  Widget _trackTile(MusicTrack track, {String? playlistName, List<MusicTrack>? queue, int index = 0}) {
    void playTrack() {
      if (queue != null && widget.onPlayQueue != null) {
        widget.onPlayQueue!(queue, index);
      } else {
        widget.onPlay(track);
      }
    }

    // Playlist rows use a custom Row instead of ListTile. ListTile's trailing
    // layout can place nested tap targets on the edge of its hit-test region;
    // keeping the menu as a normal Row child makes its full 48dp target real.
    final Widget tile;
    if (playlistName != null) {
      final playlistUris = widget.playlists[playlistName] ?? const <String>[];
      final trackPosition = playlistUris.indexOf(track.uri);
      tile = Material(
        color: Colors.transparent,
        child: Padding(
          padding: const EdgeInsetsDirectional.fromSTEB(16, 8, 8, 8),
          child: Row(
            children: [
              _CollectionArtwork(
                uri: track.uri,
                isArtist: false,
                size: 50,
                onLoadArtwork: widget.onLoadArtwork,
                fallbackIcon: Icons.music_note,
              ),
              const SizedBox(width: 16),
              Expanded(
                child: InkWell(
                  onTap: playTrack,
                  borderRadius: BorderRadius.circular(8),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(vertical: 8),
                    child: Column(
                      mainAxisSize: MainAxisSize.min,
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis),
                        const SizedBox(height: 4),
                        Text(
                          [track.artist, track.album, if (track.year.isNotEmpty) track.year, if (track.genre.isNotEmpty) track.genre].join(' · '),
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: Theme.of(context).textTheme.bodySmall,
                        ),
                      ],
                    ),
                  ),
                ),
              ),
              Builder(
                builder: (buttonContext) => Tooltip(
                  message: 'Opciones de canción en la lista',
                  child: GestureDetector(
                    key: ValueKey('playlist-track-menu-${track.uri}'),
                    behavior: HitTestBehavior.opaque,
                    onTap: () => _showPlaylistTrackMenu(
                      buttonContext,
                      playlistName: playlistName,
                      track: track,
                      trackPosition: trackPosition,
                      playlistUris: playlistUris,
                    ),
                    child: const SizedBox(
                      width: 48,
                      height: 48,
                      child: Center(child: Icon(Icons.more_vert)),
                    ),
                  ),
                ),
              ),
            ],
          ),
        ),
      );
    } else {
      tile = ListTile(
        leading: _CollectionArtwork(
          uri: track.uri,
          isArtist: false,
          size: 50,
          onLoadArtwork: widget.onLoadArtwork,
          fallbackIcon: Icons.music_note,
        ),
        title: Text(track.title, maxLines: 1, overflow: TextOverflow.ellipsis),
        subtitle: Text(
          [track.artist, track.album, if (track.year.isNotEmpty) track.year, if (track.genre.isNotEmpty) track.genre].join(' · '),
          maxLines: 1,
          overflow: TextOverflow.ellipsis,
        ),
        trailing: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            IconButton(
              tooltip: widget.favorites.contains(track.uri) ? 'Quitar de favoritos' : 'Añadir a favoritos',
              onPressed: () => widget.onFavorite(track),
              icon: Icon(
                widget.favorites.contains(track.uri) ? Icons.favorite : Icons.favorite_border,
                color: widget.favorites.contains(track.uri) ? const Color(0xFFE58DA8) : null,
              ),
            ),
            if (widget.playlists.isNotEmpty || widget.onAddToQueue != null)
              PopupMenuButton<String>(
                tooltip: 'Más opciones de canción',
                onSelected: (name) {
                  if (name == '__queue__') {
                    widget.onAddToQueue?.call(track);
                  } else {
                    widget.onAddToPlaylist(name, track);
                  }
                },
                itemBuilder: (_) => [
                  if (widget.onAddToQueue != null)
                    const PopupMenuItem(
                      value: '__queue__',
                      child: ListTile(dense: true, leading: Icon(Icons.queue_music), title: Text('Añadir a la cola')),
                    ),
                  ...widget.playlists.keys.map((name) => PopupMenuItem(value: name, child: Text('Añadir a $name'))),
                ],
                icon: const Icon(Icons.more_vert),
              ),
          ],
        ),
        onTap: playTrack,
      );
    }

    if (widget.onAddToQueue == null) return tile;
    return Dismissible(
      key: ValueKey('library-add-${playlistName ?? "library"}-${track.uri}'),
      direction: DismissDirection.startToEnd,
      confirmDismiss: (_) async {
        widget.onAddToQueue?.call(track);
        return false;
      },
      background: Container(
        margin: const EdgeInsets.symmetric(horizontal: 8, vertical: 2),
        padding: const EdgeInsets.symmetric(horizontal: 18),
        alignment: Alignment.centerLeft,
        decoration: BoxDecoration(
          color: const Color(0xFFB6A0E8).withValues(alpha: .18),
          borderRadius: BorderRadius.circular(12),
        ),
        child: const Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            Icon(Icons.queue_music_rounded, color: Color(0xFFB6A0E8)),
            SizedBox(width: 8),
            Text('Añadir a A continuación', style: TextStyle(color: Color(0xFFB6A0E8), fontWeight: FontWeight.w700)),
          ],
        ),
      ),
      child: tile,
    );
  }
}

class _CollectionArtwork extends StatefulWidget {
  const _CollectionArtwork({
    required this.uri,
    required this.isArtist,
    required this.size,
    required this.onLoadArtwork,
    required this.fallbackIcon,
  });

  final String uri;
  final bool isArtist;
  final double size;
  final Future<String?> Function(String uri) onLoadArtwork;
  final IconData fallbackIcon;

  @override
  State<_CollectionArtwork> createState() => _CollectionArtworkState();
}

class _CollectionArtworkState extends State<_CollectionArtwork> {
  late Future<String?> artworkFuture;

  @override
  void initState() {
    super.initState();
    artworkFuture = widget.onLoadArtwork(widget.uri);
  }

  @override
  void didUpdateWidget(covariant _CollectionArtwork oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.uri != widget.uri) {
      artworkFuture = widget.onLoadArtwork(widget.uri);
    }
  }

  @override
  Widget build(BuildContext context) {
    final radius = BorderRadius.circular(widget.isArtist ? widget.size / 2 : 10);
    return FutureBuilder<String?>(
      future: artworkFuture,
      builder: (context, snapshot) {
        final path = snapshot.data;
        if (path != null && path.isNotEmpty) {
          return ClipRRect(
            borderRadius: radius,
            child: Image.file(
              File(path),
              width: widget.size,
              height: widget.size,
              fit: BoxFit.cover,
              cacheWidth: 128,
              cacheHeight: 128,
              errorBuilder: (_, __, ___) => _placeholder(radius),
            ),
          );
        }
        return _placeholder(radius);
      },
    );
  }

  Widget _placeholder(BorderRadius radius) => Container(
    width: widget.size,
    height: widget.size,
    decoration: BoxDecoration(
      color: const Color(0xFF292631),
      borderRadius: radius,
    ),
    child: Icon(widget.fallbackIcon, color: const Color(0xFFD6C8F4)),
  );
}
