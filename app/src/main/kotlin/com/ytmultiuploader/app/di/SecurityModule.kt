package com.ytmultiuploader.app.di

import com.ytmultiuploader.app.data.security.KeystoreCryptoManager
import com.ytmultiuploader.app.data.security.TokenCipher
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SecurityModule {
    @Binds
    @Singleton
    abstract fun bindTokenCipher(impl: KeystoreCryptoManager): TokenCipher
}
