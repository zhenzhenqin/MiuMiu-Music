package me.sorihiko.dango.music

// AudioDecoder uses this exception for unsupported codecs. Avoid importing MusicSources.
internal class SourceAccessException(message: String) : IllegalStateException(message)
