package com.sonido.mobile

import android.app.Application
import com.sonido.mobile.data.SonidoRepository

class SonidoApp : Application() {
    val repository: SonidoRepository by lazy { SonidoRepository(this) }
}
