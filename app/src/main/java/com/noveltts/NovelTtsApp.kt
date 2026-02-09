package com.noveltts

import android.app.Application

class NovelTtsApp : Application() {

    override fun onCreate() {
        super.onCreate()
        // Database and other singletons are lazy-initialized via AppDatabase.getInstance()
    }
}
