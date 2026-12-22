package com.ytmultiuploader.app.data.remote.api

import com.ytmultiuploader.app.data.remote.dto.GoogleOAuthTokenResponseDto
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

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/token")
    suspend fun exchangePkceAuthCode(
        @Field("grant_type") grantType: String = "authorization_code",
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String? = null,
        @Field("code") code: String,
        @Field("code_verifier") codeVerifier: String,
        @Field("redirect_uri") redirectUri: String
    ): Response<GoogleOAuthTokenResponseDto>

    @FormUrlEncoded
    @POST("https://oauth2.googleapis.com/token")
    suspend fun refreshPkceToken(
        @Field("grant_type") grantType: String = "refresh_token",
        @Field("client_id") clientId: String,
        @Field("client_secret") clientSecret: String? = null,
        @Field("refresh_token") refreshToken: String
    ): Response<GoogleOAuthTokenResponseDto>

    @POST
    suspend fun refreshTokenViaProxy(
        @Url fullUrl: String,
        @Body body: TokenRefreshRequestDto
    ): Response<TokenProxyResponseDto>
}
