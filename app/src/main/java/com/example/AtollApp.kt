package com.example

import android.app.Application

class AtollApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
