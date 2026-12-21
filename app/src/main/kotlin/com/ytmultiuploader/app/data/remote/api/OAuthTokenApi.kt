package com.ytmultiuploader.app.data.remote.api

import com.ytmultiuploader.app.data.remote.dto.TokenExchangeRequestDto
import com.ytmultiuploader.app.data.remote.dto.TokenProxyResponseDto
import com.ytmultiuploader.app.data.remote.dto.TokenRefreshRequestDto
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.POST
import retrofit2.http.Url

interface OAuthTokenApi {
    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/revoke")
    suspend fun revokeToken(
        @Field("token") token: String
    ): Response<Unit>

    @POST
    suspend fun exchangeAuthCodeViaProxy(
        @Url fullUrl: String,
        @Body body: TokenExchangeRequestDto
    ): Response<TokenProxyResponseDto>

    @POST
    suspend fun refreshTokenViaProxy(
        @Url fullUrl: String,
        @Body body: TokenRefreshRequestDto
    ): Response<TokenProxyResponseDto>
}
