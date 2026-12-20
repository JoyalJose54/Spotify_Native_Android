package com.example.spotify_clone.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.FileDataSource
import androidx.media3.datasource.TransferListener
import com.example.spotify_clone.data.downloads.Downloads

/** Plays the downloaded file of a song if there is one, and streams it otherwise. */
@OptIn(UnstableApi::class)
class DownloadsFirstDataSource private constructor(private val online: DataSource) : DataSource {
    private val local = FileDataSource()
    private var active: DataSource = online

    override fun open(dataSpec: DataSpec): Long {
        val file = Downloads.fileForLink(dataSpec.uri)
        active = if (file != null) local else online
        return active.open(if (file != null) dataSpec.withUri(Uri.fromFile(file)) else dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int) = active.read(buffer, offset, length)

    override fun getUri(): Uri? = active.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active.responseHeaders

    override fun close() = active.close()

    override fun addTransferListener(transferListener: TransferListener) {
        online.addTransferListener(transferListener)
        local.addTransferListener(transferListener)
    }

    class Factory(private val online: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource() = DownloadsFirstDataSource(online.createDataSource())
    }
}
