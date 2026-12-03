package com.example.moneymatterconnector

import android.app.Application

class MoneyMatterApp : Application() {
    val container: AppContainer by lazy { AppContainer(this) }
}
