package com.musicaplayer.feature.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.musicaplayer.LocalMusicLibrary
import com.musicaplayer.LocalMusicTrack
import com.musicaplayer.preserveCachedTracksOnEmptyScan
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

class MusicLibraryViewModel(
    private val library: LocalMusicLibrary
) : ViewModel() {
    private val _tracks = MutableStateFlow<List<LocalMusicTrack>>(emptyList())
    val tracks: StateFlow<List<LocalMusicTrack>> = _tracks

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning

    private val _message = MutableStateFlow("Selecciona una carpeta de música para comenzar")
    val message: StateFlow<String> = _message

    private fun scanErrorMessage(error: Exception): String = when (error) {
        is SecurityException -> "Se perdió el permiso de la carpeta. Selecciónala nuevamente."
        else -> "No se pudo leer esta carpeta. Comprueba el acceso e inténtalo otra vez."
    }

    fun setTracks(value: List<LocalMusicTrack>) {
        _tracks.value = value
    }

    fun updateTracks(transform: (List<LocalMusicTrack>) -> List<LocalMusicTrack>) {
        _tracks.value = transform(_tracks.value)
    }

    fun setMessage(value: String) {
        _message.value = value
    }

    fun enrichCachedMetadata() {
        viewModelScope.launch {
            runCatching {
                library.enrichCachedMetadata {
                    _tracks.value = library.cachedTracks()
                }
            }
            val refreshed = runCatching { library.cachedTracks() }.getOrDefault(emptyList())
            if (refreshed.isNotEmpty()) _tracks.value = refreshed
        }
    }

    fun scanDeviceStorage() {
        viewModelScope.launch {
            _scanning.value = true
            _message.value = "Buscando música dentro de la carpeta seleccionada…"
            try {
                val cachedBeforeScan = _tracks.value.ifEmpty { runCatching { library.cachedTracks() }.getOrDefault(emptyList()) }
                val found = library.scanMediaStore()
                _tracks.value = preserveCachedTracksOnEmptyScan(found, cachedBeforeScan)
                _message.value = if (found.isNotEmpty()) "${_tracks.value.size} pistas en tu biblioteca" else if (cachedBeforeScan.isNotEmpty()) "No se pudo actualizar el catálogo; conservamos tus canciones guardadas" else "No se encontraron archivos FLAC o MP3. Puedes elegir una carpeta como alternativa."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = scanErrorMessage(error)
            } finally { _scanning.value = false }
        }
    }

    fun scanFolder(uri: Uri) {
        viewModelScope.launch {
            _scanning.value = true
            _message.value = "Comprobando canciones nuevas y cambios…"
            try {
                val cachedBeforeScan = _tracks.value.ifEmpty {
                    runCatching { library.cachedTracks() }.getOrDefault(emptyList())
                }
                val found = library.scan(uri)
                _tracks.value = preserveCachedTracksOnEmptyScan(found, cachedBeforeScan)
                _message.value = when {
                    found.isNotEmpty() -> "${_tracks.value.size} pistas en tu biblioteca"
                    cachedBeforeScan.isNotEmpty() ->
                        "La carpeta no respondió; conservamos tus ${cachedBeforeScan.size} canciones guardadas"
                    else -> "No se encontraron archivos compatibles en esta carpeta"
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _message.value = scanErrorMessage(error)
            } finally {
                _scanning.value = false
            }
        }
    }
}
