package com.rokib3101.msfiles

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import com.rokib3101.msfiles.data.OperationManager

class MsFilesApp : Application(), ImageLoaderFactory {
    /** Lives as long as the process, so a copy survives the screen being closed. */
    val operations by lazy { OperationManager(this) }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .components { add(VideoFrameDecoder.Factory()) }
        .build()
}
