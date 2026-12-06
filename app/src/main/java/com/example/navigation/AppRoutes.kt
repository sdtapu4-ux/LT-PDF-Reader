package com.example.navigation

import kotlinx.serialization.Serializable

sealed interface LtRoute {
    @Serializable data object Home : LtRoute
    @Serializable data object FolderSetup : LtRoute
    @Serializable data class Reader(val uriString: String? = null) : LtRoute
    @Serializable data object CreatePdf : LtRoute
    @Serializable data class Editor(val uriString: String? = null) : LtRoute
    @Serializable data object Scanner : LtRoute
    @Serializable data class MergeSplit(val mode: String = "MERGE") : LtRoute
    @Serializable data class Organize(val uriString: String? = null) : LtRoute
    @Serializable data object Converter : LtRoute
    @Serializable data class Security(val uriString: String? = null) : LtRoute
    @Serializable data class Signature(val uriString: String? = null) : LtRoute
    @Serializable data class Compressor(val uriString: String? = null) : LtRoute
    @Serializable data object OcrTools : LtRoute
    @Serializable data class Forms(val uriString: String? = null) : LtRoute
    @Serializable data object Compare : LtRoute
    @Serializable data object Settings : LtRoute
}
